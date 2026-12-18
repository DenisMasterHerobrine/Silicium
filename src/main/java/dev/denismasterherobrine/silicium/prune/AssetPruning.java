package dev.denismasterherobrine.silicium.prune;

import com.google.gson.JsonObject;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.model.ModelLoadingData;
import dev.denismasterherobrine.silicium.model.ReleasableResourceMap;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.model.AtlasSet;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AssetPruning {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    public static final ResourceLocation PROBE = ResourceLocation.fromNamespaceAndPath("silicium", "asset_pruning_probe");
    private static final Set<ResourceLocation> PRUNABLE = Set.of(ResourceLocation.withDefaultNamespace("blocks"));
    private static final Set<String> PLAIN_SECTIONS = Set.of("animation", "texture", "gui", "villager");
    private static final long GRAPH_TIMEOUT_SECONDS = 180;

    private static final ThreadLocal<ListContext> LISTING = new ThreadLocal<>();
    private static final boolean[] PROBED = new boolean[2];
    private static volatile Session current;
    private static volatile Boolean hooksReady;
    private static volatile boolean selfTesting;
    private static volatile List<Pattern> keepPatterns;
    private static final Set<ResourceLocation> WATCHED = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, Restored> RESTORED = new ConcurrentHashMap<>();
    private static final AtomicBoolean RESTORED_REPORT_PENDING = new AtomicBoolean();
    private static final Map<ResourceLocation, Set<ResourceLocation>> LEFT_OUT = new ConcurrentHashMap<>();

    private static final AtomicLong TEXTURES_LISTED = new AtomicLong();
    private static final AtomicLong TEXTURES_PRUNED = new AtomicLong();
    private static final AtomicLong MODELS_LISTED = new AtomicLong();
    private static final AtomicLong MODELS_PRUNED = new AtomicLong();
    private static final AtomicLong BLOCKSTATES_PRUNED = new AtomicLong();
    private static final AtomicLong FILES_ON_DEMAND = new AtomicLong();
    private static volatile long lastWalkMillis = -1;
    private static volatile boolean lastWalkCached;

    private AssetPruning() {
    }

    private record Restored(String by, ModelResourceLocation model) {
    }

    private record Expectation(ResourceLocation atlasId, Collection<MetadataSectionSerializer<?>> sections) {
    }

    static final class Session {
        final ResourceManager resources;
        final CompletableFuture<AssetWalk.Graph> graph = new CompletableFuture<>();
        final Map<ResourceLocation, Expectation> expected = new ConcurrentHashMap<>();
        final Map<ResourceLocation, ListContext> listed = new ConcurrentHashMap<>();
        volatile FilteredResourceManager filtered;

        Session(ResourceManager resources) {
            this.resources = resources;
        }

        AssetWalk.Graph awaitGraph() {
            try {
                return this.graph.get(GRAPH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                LOGGER.warn("[Silicium] Asset pruning: the reference walk did not finish; nothing is left out in this reload", e);
                return null;
            }
        }
    }

    static final class ListContext {
        final Session session;
        final AssetWalk.Graph graph;
        final ResourceLocation atlasId;
        final Map<ResourceLocation, Resource> pruned = new HashMap<>();
        final Map<ResourceLocation, String> kept = new TreeMap<>();
        final Set<ResourceLocation> keptForNow = new HashSet<>();
        private final Set<ResourceLocation> cachedPruned;
        private final Set<String> referenced;
        private final CodeStrings code;
        private final LearnedAssets learned = LearnedAssets.get();
        int listed;
        int keptByCode;
        int keptByMetadata;

        ListContext(Session session, AssetWalk.Graph graph, ResourceLocation atlasId) {
            this.session = session;
            this.graph = graph;
            this.atlasId = atlasId;
            this.cachedPruned = graph.cachedTextures != null ? graph.cachedTextures.getOrDefault(atlasId, Set.of()) : null;
            this.referenced = graph.referenced;
            this.code = graph.code;
        }

        boolean prune(ResourceLocation id, Resource resource) {
            this.listed++;
            if (this.cachedPruned != null) {
                if (!this.cachedPruned.contains(id)) {
                    return false;
                }
            } else if (this.referenced == null || this.code == null || this.referenced.contains(id.toString())) {
                return false;
            } else if (!this.graph.removedTextures.contains(id)) {
                String source = this.code.textureNamedBy(id.getNamespace(), id.getPath());
                if (source != null) {
                    this.keptByCode++;
                    this.kept.put(id, "named in the code of " + source);
                    return false;
                }
                if (hasModMetadata(resource)) {
                    this.keptByMetadata++;
                    this.kept.put(id, "its .mcmeta file has a section of another mod");
                    return false;
                }
            }
            if (this.learned.hasTexture(this.atlasId, id)) {
                this.keptForNow.add(id);
                this.kept.put(id, "asked for in an earlier session");
                return false;
            }
            if (keptByConfig(id)) {
                this.keptForNow.add(id);
                this.kept.put(id, "assets.keep");
                return false;
            }
            return true;
        }
    }

    public static void begin(ResourceManager resources) {
        Session session = new Session(resources);
        current = session;
        Thread thread = new Thread(() -> {
            AssetWalk.Graph graph = null;
            try {
                if (FeatureManager.isEnabled(Feature.ASSET_PRUNING) && hooksReady()) {
                    graph = AssetWalk.run(resources);
                }
                if (graph != null) {
                    lastWalkMillis = graph.millis;
                    lastWalkCached = graph.cached;
                }
            } catch (Throwable t) {
                LOGGER.error("[Silicium] Asset pruning: the reference walk failed; nothing is left out in this reload", t);
            }
            session.graph.complete(graph);
        }, "Silicium Assets");
        thread.setDaemon(true);
        thread.start();
        Background.schedule(() -> {
            AssetWalk.Graph graph = session.graph.getNow(null);
            if (graph != null && session.listed.isEmpty()) {
                graph.release();
            }
            if (current == session && session.graph.isDone() && session.listed.isEmpty()) {
                current = null;
            }
        }, 10, TimeUnit.MINUTES);
    }

    public static void expectAtlas(ResourceManager resources, ResourceLocation atlasId, ResourceLocation atlasLocation,
                                   Collection<MetadataSectionSerializer<?>> sections) {
        Session session = current;
        if (session != null && session.resources == resources && PRUNABLE.contains(atlasId)) {
            session.expected.put(atlasLocation, new Expectation(atlasId, sections));
        }
    }

    public static void beginListing(ResourceManager resources, ResourceLocation atlasId) {
        LISTING.remove();
        Session session = current;
        if (session == null || session.resources != resources || atlasId == null || !PRUNABLE.contains(atlasId)
                || session.expected.values().stream().noneMatch(expectation -> expectation.atlasId().equals(atlasId))) {
            return;
        }
        AssetWalk.Graph graph = session.awaitGraph();
        if (graph == null || !hooksReady()) {
            return;
        }
        LISTING.set(new ListContext(session, graph, atlasId));
    }

    public static void endListing() {
        ListContext context = LISTING.get();
        if (context != null) {
            LISTING.remove();
            context.session.listed.put(context.atlasId, context);
        }
    }

    public static SpriteSource.Output filterOutput(SpriteSource.Output output) {
        ListContext context = LISTING.get();
        return context != null ? new FilteringOutput(output, context) : output;
    }

    private record FilteringOutput(SpriteSource.Output delegate, ListContext context) implements SpriteSource.Output {
        @Override
        public void add(ResourceLocation id, Resource resource) {
            if (this.context.prune(id, resource)) {
                this.context.pruned.put(id, resource);
            } else {
                this.context.pruned.remove(id);
                this.delegate.add(id, resource);
            }
        }

        @Override
        public void add(ResourceLocation id, SpriteSource.SpriteSupplier supplier) {
            this.context.pruned.remove(id);
            this.delegate.add(id, supplier);
        }

        @Override
        public void removeAll(java.util.function.Predicate<ResourceLocation> filter) {
            this.context.pruned.keySet().removeIf(filter);
            this.delegate.removeAll(filter);
        }
    }

    public static int heightWithRoom(ResourceLocation atlasLocation, Collection<SpriteContents> sprites, int width, int height, int mipLevel, int maxHeight) {
        Session session = current;
        Expectation expectation = session != null ? session.expected.get(atlasLocation) : null;
        ListContext context = expectation != null ? session.listed.get(expectation.atlasId()) : null;
        if (context == null || context.pruned.isEmpty()) {
            return height;
        }
        try {
            int needed = AtlasRoom.needed(context.pruned, context.graph.removedTextures, context.learned.loaded(context.graph.fingerprint), mipLevel);
            return AtlasTrim.isTerrain(atlasLocation)
                    ? AtlasRoom.terrainHeight(sprites, AtlasTrim.side(atlasLocation, width), AtlasTrim.side(atlasLocation, height), mipLevel, needed, maxHeight)
                    : AtlasRoom.height(sprites, width, height, mipLevel, needed, maxHeight);
        } catch (RuntimeException e) {
            LOGGER.warn("[Silicium] Asset pruning: could not tell how much room the {} atlas needs", context.atlasId, e);
            return height;
        }
    }

    public static void stitched(ResourceLocation atlasLocation, SpriteLoader.Preparations preparations) {
        Session session = current;
        Expectation expectation = session != null ? session.expected.remove(atlasLocation) : null;
        ListContext context = expectation != null ? session.listed.remove(expectation.atlasId()) : null;
        if (context == null || preparations == null) {
            return;
        }
        context.pruned.keySet().removeAll(preparations.regions().keySet());
        TEXTURES_LISTED.addAndGet(context.listed);
        TEXTURES_PRUNED.addAndGet(context.pruned.size());
        AssetWalk.Graph graph = context.graph;
        Set<ResourceLocation> removed = new HashSet<>(context.pruned.keySet());
        removed.retainAll(graph.removedTextures);
        if (context.pruned.isEmpty()) {
            LOGGER.info("[Silicium] Asset pruning: all {} folder textures of the {} atlas are in use", context.listed, context.atlasId);
        } else {
            PrunedAtlas state = new PrunedAtlas(context.atlasId, atlasLocation, preparations, context.pruned, expectation.sections(), graph.fingerprint);
            PrunedAtlas.register(preparations, state);
            LOGGER.info("[Silicium] Asset pruning: left {} of {} folder textures out of the {} atlas, nothing uses them{} ({} sprites, {}x{}, "
                            + "room to restore {} of {} cells of {} px){}",
                    context.pruned.size(), context.listed, context.atlasId,
                    removed.isEmpty() ? "" : "; " + removed.size() + " of them are of content Dominion Annihilator removed",
                    preparations.regions().size(), preparations.width(), preparations.height(), state.freeCells(), state.cells(), state.cellSize(),
                    graph.cached ? " [cached walk]" : " [kept: " + context.keptByCode + " named in code, "
                            + context.keptByMetadata + " with mod metadata, " + context.keptForNow.size() + " used in earlier sessions or by assets.keep]");
        }
        LEFT_OUT.put(atlasLocation, Set.copyOf(context.pruned.keySet()));
        RESTORED.clear();
        WATCHED.clear();
        WATCHED.addAll(context.learned.textures(context.atlasId));
        WATCHED.retainAll(preparations.regions().keySet());
        Set<ResourceLocation> prunable = new HashSet<>(context.pruned.keySet());
        prunable.addAll(context.keptForNow);
        if (graph.cachedKept != null) {
            graph.cachedKept.forEach(context.kept::putIfAbsent);
        }
        Map<ResourceLocation, String> kept = new TreeMap<>(context.kept);
        kept.keySet().removeAll(context.keptForNow);
        AssetTrace trace = graph.trace;
        Report report = new Report(context.atlasId, context.listed, preparations.regions().size(), prunable, Set.copyOf(context.pruned.keySet()), removed,
                context.kept, context.keptForNow);
        Background.execute(() -> {
            if (!graph.cached && trace == null) {
                PruneCache.write(new PruneCache.Data(graph.fingerprint, graph.prunedModels, Map.of(context.atlasId, prunable),
                        graph.removedTextures, kept));
            }
            writeReport(report, graph, trace);
        });
        if (session.expected.isEmpty()) {
            graph.release();
            if (current == session) {
                current = null;
            }
        }
    }

    static void restored(ResourceLocation atlasId, ResourceLocation texture, boolean remember) {
        if (selfTesting) {
            return;
        }
        if (remember) {
            LearnedAssets.get().texture(atlasId, texture);
        }
        Restored reason = new Restored(Requester.describe() + (remember ? "" : " (not remembered: no such item is registered)"), BakeContext.current());
        RESTORED.putIfAbsent(texture, reason);
        LOGGER.debug("[Silicium] Asset pruning: restored texture {} into the {} atlas, asked for by {}", texture, atlasId, reason);
        if (RESTORED_REPORT_PENDING.compareAndSet(false, true)) {
            Background.schedule(AssetPruning::writeRestoredReport, 20, TimeUnit.SECONDS);
        }
    }

    public static void requested(ResourceLocation texture) {
        if (!WATCHED.isEmpty() && WATCHED.remove(texture)) {
            PRUNABLE.forEach(atlas -> {
                if (LearnedAssets.get().hasTexture(atlas, texture)) {
                    LearnedAssets.get().texture(atlas, texture);
                }
            });
        }
    }

    public static Set<ResourceLocation> removedTextures(ResourceManager resources) {
        Session session = current;
        AssetWalk.Graph graph = session != null && session.resources == resources ? session.awaitGraph() : null;
        return graph != null ? graph.removedTextures : null;
    }

    public static Set<ResourceLocation> leftOut(ResourceLocation atlasLocation) {
        Session session = current;
        Expectation expectation = session != null ? session.expected.get(atlasLocation) : null;
        ListContext context = expectation != null ? session.listed.get(expectation.atlasId()) : null;
        return context != null ? Set.copyOf(context.pruned.keySet()) : LEFT_OUT.get(atlasLocation);
    }

    private static boolean hasModMetadata(Resource resource) {
        try {
            ResourceMetadata metadata = resource.metadata();
            if (metadata == ResourceMetadata.EMPTY) {
                return false;
            }
            for (Field field : metadata.getClass().getDeclaredFields()) {
                if (field.getType() == JsonObject.class) {
                    field.setAccessible(true);
                    JsonObject json = (JsonObject) field.get(metadata);
                    return json == null || !PLAIN_SECTIONS.containsAll(json.keySet());
                }
            }
            return true;
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }

    static Pattern globToPattern(String glob) {
        return Pattern.compile(("\\Q" + glob + "\\E").replace("*", "\\E.*\\Q"));
    }

    private static boolean keptByConfig(ResourceLocation id) {
        List<Pattern> patterns = keepPatterns;
        if (patterns == null) {
            patterns = new ArrayList<>();
            for (String glob : SiliciumConfig.get().assetKeep()) {
                patterns.add(globToPattern(glob));
            }
            keepPatterns = patterns;
        }
        if (patterns.isEmpty()) {
            return false;
        }
        String name = id.toString();
        for (Pattern pattern : patterns) {
            if (pattern.matcher(name).matches()) {
                return true;
            }
        }
        return false;
    }

    public static void probed(int hook) {
        PROBED[hook] = true;
    }

    private static boolean hooksReady() {
        Boolean ready = hooksReady;
        if (ready == null) {
            synchronized (AssetPruning.class) {
                ready = hooksReady;
                if (ready == null) {
                    String problem = hookProblem();
                    if (problem != null) {
                        FeatureManager.disableAtRuntime(Feature.ASSET_PRUNING, problem);
                    }
                    hooksReady = ready = problem == null;
                }
            }
        }
        return ready && !FeatureManager.isRuntimeDisabled(Feature.ASSET_PRUNING);
    }

    private static String hookProblem() {
        try {
            String problem = PruneHooks.problem();
            if (problem != null) {
                return problem;
            }
            TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
            try {
                atlas.getSprite(PROBE);
            } catch (IllegalStateException e) {
                // The atlas is empty before the first load; the hook runs before the game notices
            }
            if (!PROBED[0]) {
                return "the TextureAtlas.getSprite hook is not active";
            }
            new AtlasSet.StitchResult(atlas, new SpriteLoader.Preparations(0, 0, 0, null, Map.of(), CompletableFuture.completedFuture(null)))
                    .getSprite(PROBE);
            if (!PROBED[1]) {
                return "the AtlasSet.StitchResult.getSprite hook is not active";
            }
            return null;
        } catch (Throwable t) {
            return "checking the sprite lookup hooks failed: " + t;
        }
    }

    public static ResourceManager filteredManager(ResourceManager resources) {
        Session session = current;
        if (session == null || session.resources != resources) {
            return resources;
        }
        FilteredResourceManager filtered = session.filtered;
        if (filtered == null) {
            session.filtered = filtered = new FilteredResourceManager(resources, session);
        }
        return filtered;
    }

    private static FilteredResourceManager filteredFor(ResourceManager resources) {
        if (resources instanceof FilteredResourceManager filtered) {
            return filtered;
        }
        Session session = current;
        return session != null && session.resources == resources ? session.filtered : null;
    }

    public static CompletableFuture<Map<ResourceLocation, BlockModel>> lazyModels(
            CompletableFuture<Map<ResourceLocation, BlockModel>> original, ResourceManager resources) {
        FilteredResourceManager filtered = filteredFor(resources);
        if (filtered == null) {
            return original;
        }
        filtered.modelsArmed.complete(true);
        return original.thenApply(map -> {
            Set<ResourceLocation> unparsed = filtered.unparsedModels;
            if (unparsed == null || unparsed.isEmpty() || map == null) {
                return map;
            }
            ResourceManager real = filtered.delegate();
            return wrap(map, parsed -> new PartialResourceMap<>("model", parsed, unparsed, LearnedAssets.get().models(),
                    file -> real.getResource(file).map(resource -> ModelLoadingData.parseModel(file, resource)).orElse(null),
                    file -> {
                        if (unparsed.contains(file)) {
                            FILES_ON_DEMAND.incrementAndGet();
                        }
                        LearnedAssets.get().model(file);
                    }));
        });
    }

    public static CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> lazyBlockStates(
            CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> original, ResourceManager resources) {
        FilteredResourceManager filtered = filteredFor(resources);
        if (filtered == null) {
            return original;
        }
        filtered.blockStatesArmed.complete(true);
        return original.thenApply(map -> {
            Set<ResourceLocation> unparsed = filtered.unparsedBlockStates;
            if (unparsed == null || unparsed.isEmpty() || map == null) {
                return map;
            }
            ResourceManager real = filtered.delegate();
            return wrap(map, parsed -> new PartialResourceMap<>("blockstate", parsed, unparsed, Set.of(), file -> {
                List<Resource> stack = real.getResourceStack(file);
                return stack.isEmpty() ? null : ModelLoadingData.parseBlockState(file, stack);
            }, file -> FILES_ON_DEMAND.incrementAndGet()));
        });
    }

    private static <V> Map<ResourceLocation, V> wrap(Map<ResourceLocation, V> map, java.util.function.UnaryOperator<Map<ResourceLocation, V>> partial) {
        if (map instanceof ReleasableResourceMap<V> releasable) {
            releasable.wrapLoaded(partial);
            return releasable;
        }
        return partial.apply(map);
    }

    static void countModels(int listed, int pruned) {
        MODELS_LISTED.addAndGet(listed);
        MODELS_PRUNED.addAndGet(pruned);
        if (pruned > 0) {
            LOGGER.info("[Silicium] Asset pruning: {} of {} model files are not parsed, nothing reaches them", pruned, listed);
        }
    }

    static void countBlockStates(int listed, int pruned) {
        BLOCKSTATES_PRUNED.addAndGet(pruned);
        if (pruned > 0) {
            LOGGER.info("[Silicium] Asset pruning: {} of {} blockstate files are not parsed, their blocks do not exist", pruned, listed);
        }
    }

    private record Report(ResourceLocation atlasId, int listed, int sprites, Set<ResourceLocation> prunable, Set<ResourceLocation> pruned,
                          Set<ResourceLocation> removed, Map<ResourceLocation, String> kept, Set<ResourceLocation> keptForNow) {
    }

    private static void writeReport(Report report, AssetWalk.Graph graph, AssetTrace trace) {
        List<String> lines = new ArrayList<>();
        lines.add("Silicium asset pruning - last resource reload");
        lines.add("");
        lines.add("Atlas " + report.atlasId() + ": " + report.sprites() + " sprites. " + report.listed() + " textures were listed from folders; "
                + report.pruned().size() + " of them were left out, nothing uses them.");
        if (!report.removed().isEmpty()) {
            lines.add(report.removed().size() + " of those belong to blocks and items Dominion Annihilator removed (marked with [removed]).");
        }
        lines.add(report.kept().size() + " textures no registered block or item uses are in the atlas all the same (listed below with the reason).");
        lines.add("Model files: " + graph.prunedModels.size() + (graph.modelFiles > 0 ? " of " + graph.modelFiles : "")
                + " are reached by no registered block or item and not parsed"
                + (graph.cached ? " (result of an earlier walk, the pack did not change)." : "."));
        if (graph.hiddenContent > 0) {
            lines.add(graph.hiddenContent + " registered blocks and items are not offered in this pack (assets.hidden, or the feature switches of their mod).");
        }
        lines.add("");
        lines.add("A texture or model that is used after all is loaded the moment it is asked for; logs/silicium-assets-restored.txt names those");
        lines.add("and what asked for them. They are remembered in silicium-cache/asset-learned.txt (" + LearnedAssets.get().textureCount()
                + " textures so far).");
        lines.add("config/silicium.properties: assets.keep always keeps assets (e.g. mymod:block/*), assets.explain lists here what uses a");
        lines.add("texture, assets.hidden names registered blocks and items players cannot get in this pack.");
        lines.add("The numbers of a texture viewer differ from these as soon as something was restored, and by the textures that do not come");
        lines.add("from a folder (palettes, stitched by mods).");
        if (trace != null) {
            lines.add("");
            lines.add("What uses the textures of assets.explain (nothing is listed for a texture nothing uses):");
            lines.addAll(trace.explain());
        }
        lines.add("");
        lines.add("Textures left out of " + report.atlasId() + ":");
        TreeSet<String> sorted = new TreeSet<>();
        report.pruned().forEach(id -> sorted.add(report.removed().contains(id) ? id + " [removed]" : id.toString()));
        lines.addAll(sorted);
        lines.add("");
        lines.add("Textures kept although no registered block or item uses them:");
        report.kept().forEach((id, reason) -> lines.add(id + " - " + reason));
        lines.add("");
        lines.add("Model files not reached:");
        TreeSet<String> models = new TreeSet<>();
        graph.prunedModels.forEach(id -> models.add(id.toString()));
        lines.addAll(models);
        writeLines("silicium-assets.txt", lines);
    }

    private static void writeRestoredReport() {
        RESTORED_REPORT_PENDING.set(false);
        Map<String, Integer> byReason = new TreeMap<>();
        RESTORED.values().forEach(reason -> byReason.merge(reason.by(), 1, Integer::sum));
        List<String> lines = new ArrayList<>();
        lines.add("Silicium asset pruning - textures restored since the last resource reload: " + RESTORED.size());
        lines.add("");
        lines.add("They had been left out because nothing Silicium can read uses them, and something asked for them after all.");
        lines.add("Textures of mods that put their names together at runtime turn up here once and are remembered; many that are not");
        lines.add("remembered mean a mod that goes through every model of the game.");
        lines.add("");
        byReason.forEach((reason, count) -> lines.add(count + " asked for by " + reason));
        lines.add("");
        new TreeMap<>(RESTORED).forEach((texture, reason) -> lines.add(texture + " - " + reason.by()
                + (reason.model() != null ? " (" + reason.model() + ")" : "")));
        writeLines("silicium-assets-restored.txt", lines);
    }

    private static void writeLines(String name, List<String> lines) {
        Path file = FMLPaths.GAMEDIR.get().resolve("logs").resolve(name);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[Silicium] Asset pruning: could not write {}", file, e);
        }
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("assetTexturesListed", TEXTURES_LISTED.get());
        result.put("assetTexturesPruned", TEXTURES_PRUNED.get());
        result.put("assetTexturesRestored", PrunedAtlas.RESTORED.get());
        result.put("assetTexturesRestoreFailed", PrunedAtlas.RESTORE_FAILED.get());
        result.put("assetModelsListed", MODELS_LISTED.get());
        result.put("assetModelsPruned", MODELS_PRUNED.get());
        result.put("assetBlockStatesPruned", BLOCKSTATES_PRUNED.get());
        result.put("assetFilesParsedOnDemand", FILES_ON_DEMAND.get());
        result.put("assetWalkMillis", lastWalkMillis);
        result.put("assetWalkCached", lastWalkCached);
    }

    public static List<String> selfTest(PrunedAtlas state, TextureAtlas atlas) {
        List<String> lines = new ArrayList<>();
        if (state == null) {
            lines.add("asset pruning: nothing was left out of the " + atlas.location() + " atlas"
                    + (FeatureManager.isEnabled(Feature.ASSET_PRUNING) ? "" : " (feature off)"));
            return lines;
        }
        selfTesting = true;
        try {
            TextureAtlasSprite missing = atlas.getSprite(MissingTextureAtlasSprite.getLocation());
            int checked = 0;
            int failed = 0;
            for (ResourceLocation id : state.prunedTextures()) {
                if (checked == 3) {
                    break;
                }
                checked++;
                TextureAtlasSprite sprite = atlas.getSprite(id);
                boolean ok = sprite != missing && sprite.contents().name().equals(id) && sprite.contents().width() > 0
                        && sprite == atlas.getSprite(id) && atlas.getTextures().get(id) == sprite
                        && sprite.getU0() >= 0 && sprite.getU1() <= 1 && sprite.getV0() >= 0 && sprite.getV1() <= 1;
                if (!ok) {
                    failed++;
                    lines.add("asset pruning: FAILED to restore " + id + " (got " + sprite + ")");
                }
            }
            boolean unknownMissing = atlas.getSprite(ResourceLocation.fromNamespaceAndPath("silicium", "no_such_texture")) == missing;
            lines.add("asset pruning: " + (failed == 0 && unknownMissing ? "OK" : "FAILED") + " - restored " + (checked - failed) + " of " + checked
                    + " left-out textures on demand, unknown texture gives the missing sprite: " + unknownMissing + ", "
                    + state.prunedTextures().size() + " left out, room for " + state.freeCells() + " more cells");
        } catch (Throwable t) {
            lines.add("asset pruning: FAILED - " + t);
        } finally {
            selfTesting = false;
        }
        return lines;
    }
}
