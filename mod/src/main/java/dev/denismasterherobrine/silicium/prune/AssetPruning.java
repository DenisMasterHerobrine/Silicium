package dev.denismasterherobrine.silicium.prune;

import com.google.gson.JsonObject;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
import dev.denismasterherobrine.silicium.client.Game;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//? if bakery {
import dev.denismasterherobrine.silicium.model.ModelLoadingData;
import dev.denismasterherobrine.silicium.model.ReleasableResourceMap;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
//?}
//? if <1.21.11 {
import net.minecraft.client.resources.model.AtlasSet;
//?} elif >=26.1 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.sprite.SpriteId;
*///?} else {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.Material;
*///?}

public final class AssetPruning {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    public static final ResourceLocation PROBE = ResourceLocation.fromNamespaceAndPath("silicium", "asset_pruning_probe");
    // Before 1.21.11 items have no atlas of their own.
    //? if >=1.21.11 {
    /*private static final List<ResourceLocation> PRUNABLE = List.of(ResourceLocation.withDefaultNamespace("blocks"), ResourceLocation.withDefaultNamespace("items"));
    *///?} else {
    private static final List<ResourceLocation> PRUNABLE = List.of(ResourceLocation.withDefaultNamespace("blocks"));
    //?}
    private static final Set<String> PLAIN_SECTIONS = Set.of("animation", "texture", "gui", "villager");
    private static final long GRAPH_TIMEOUT_SECONDS = 180;

    private static final ThreadLocal<ListContext> LISTING = new ThreadLocal<>();
    private static final boolean[] PROBED = new boolean[3];
    private static volatile Session current;
    private static WeakReference<ResourceManager> lastResources;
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

    // model: what was being baked, null if nothing was or it is not known.
    private record Restored(String by, Object model) {
    }

    private record Expectation(ResourceLocation atlasId, SpriteResourceLoader loader, int mipLevel) {
    }

    static final class Session {
        final ResourceManager resources;
        final CompletableFuture<AssetWalk.Graph> graph = new CompletableFuture<>();
        final Map<ResourceLocation, Expectation> expected = new ConcurrentHashMap<>();
        final Map<ResourceLocation, ListContext> listed = new ConcurrentHashMap<>();
        final List<Report> reports = new ArrayList<>();
        final Map<ResourceLocation, Map<ResourceLocation, ImageSize>> prunable = new HashMap<>();
        final Map<ResourceLocation, Map<ResourceLocation, String>> kept = new HashMap<>();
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
        final Map<ResourceLocation, Resource> keptForNow = new HashMap<>();
        // The sizes of everything the walk would leave out.
        Map<ResourceLocation, ImageSize> sizes = Map.of();
        private final Map<ResourceLocation, ImageSize> cachedPruned;
        private final Set<String> referenced;
        private final CodeStrings code;
        private final LearnedAssets learned = LearnedAssets.get();
        int listed;
        int keptByCode;
        int keptByMetadata;
        int mipLimit = Integer.MAX_VALUE;

        ListContext(Session session, AssetWalk.Graph graph, ResourceLocation atlasId) {
            this.session = session;
            this.graph = graph;
            this.atlasId = atlasId;
            this.cachedPruned = graph.cachedTextures != null ? graph.cachedTextures.getOrDefault(atlasId, Map.of()) : null;
            this.referenced = graph.referenced;
            this.code = graph.code;
        }

        boolean prune(ResourceLocation id, Resource resource) {
            this.listed++;
            if (this.cachedPruned != null) {
                if (!this.cachedPruned.containsKey(id)) {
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
                this.keepForNow(id, resource);
                this.kept.put(id, "asked for in an earlier session");
                return false;
            }
            if (keptByConfig(id)) {
                this.keepForNow(id, resource);
                this.kept.put(id, "assets.keep");
                return false;
            }
            return true;
        }

        private void keepForNow(ResourceLocation id, Resource resource) {
            this.keptForNow.put(id, resource);
        }

        private void measure() {
            if (this.cachedPruned != null) {
                this.sizes = this.cachedPruned;
            } else {
                Map<ResourceLocation, Resource> all = new HashMap<>(this.pruned);
                all.putAll(this.keptForNow);
                Map<ResourceLocation, ImageSize> found = new ConcurrentHashMap<>();
                all.entrySet().parallelStream().forEach(entry -> found.put(entry.getKey(), ImageSize.of(entry.getValue())));
                this.sizes = found;
            }
            this.pruned.keySet().forEach(id -> this.mipLimit = Math.min(this.mipLimit, this.sizes.getOrDefault(id, ImageSize.UNKNOWN).mipLimit()));
        }

        Map<ResourceLocation, ImageSize> sizesLeftOut() {
            Map<ResourceLocation, ImageSize> leftOut = new HashMap<>(this.sizes);
            leftOut.keySet().retainAll(this.pruned.keySet());
            return leftOut;
        }
    }

    // The first of the game's loaders to start calls it, the others do nothing.
    public static synchronized void begin(ResourceManager resources) {
        if (lastResources != null && lastResources.get() == resources) {
            return;
        }
        lastResources = new WeakReference<>(resources);
        Session session = new Session(resources);
        current = session;
        RESTORED.clear();
        WATCHED.clear();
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

    public static void expectAtlas(ResourceManager resources, ResourceLocation atlasId, ResourceLocation atlasLocation, SpriteResourceLoader loader,
                                   int mipLevel) {
        Session session = current;
        if (session != null && session.resources == resources && PRUNABLE.contains(atlasId)) {
            session.expected.put(atlasLocation, new Expectation(atlasId, loader, mipLevel));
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
            context.measure();
            context.session.listed.put(context.atlasId, context);
        }
    }

    // Textures left out must not raise the level: the atlas would look different, and an uneven one could not be restored.
    public static int mipLevel(ResourceLocation atlasLocation, int mipLevel) {
        ListContext context = contextOf(atlasLocation);
        return context != null ? Math.min(mipLevel, context.mipLimit) : mipLevel;
    }

    private static ListContext contextOf(ResourceLocation atlasLocation) {
        Session session = current;
        Expectation expectation = session != null ? session.expected.get(atlasLocation) : null;
        return expectation != null ? session.listed.get(expectation.atlasId()) : null;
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
        //? if >=1.21.11 {
        /*public void add(ResourceLocation id, SpriteSource.DiscardableLoader supplier) {
        *///?} else {
        public void add(ResourceLocation id, SpriteSource.SpriteSupplier supplier) {
        //?}
            this.context.pruned.remove(id);
            this.delegate.add(id, supplier);
        }

        @Override
        public void removeAll(java.util.function.Predicate<ResourceLocation> filter) {
            this.context.pruned.keySet().removeIf(filter);
            this.delegate.removeAll(filter);
        }
    }

    public static int heightWithRoom(ResourceLocation atlasLocation, Stitcher<?> stitcher, int width, int height, int mipLevel, int padding, int maxHeight) {
        ListContext context = contextOf(atlasLocation);
        if (context == null || context.pruned.isEmpty()) {
            return height;
        }
        try {
            int realWidth = AtlasTrim.side(atlasLocation, width);
            int realHeight = AtlasTrim.side(atlasLocation, height);
            boolean loadedBefore = context.learned.loaded(context.graph.fingerprint);
            List<ImageSize> wanted = AtlasRoom.wanted(context.sizesLeftOut(), context.graph.removedTextures, loadedBefore, padding);
            return AtlasRoom.height(CellMap.of(stitcher, realWidth, realHeight, mipLevel), wanted, realWidth, realHeight, padding, maxHeight,
                    AtlasTrim.isTerrain(atlasLocation), loadedBefore);
        } catch (RuntimeException e) {
            LOGGER.warn("[Silicium] Asset pruning: could not tell how much room the {} atlas needs", context.atlasId, e);
            return height;
        }
    }

    public static void stitched(ResourceLocation atlasLocation, SpriteLoader.Preparations preparations) {
        Session session = current;
        Expectation expectation = session != null ? session.expected.get(atlasLocation) : null;
        if (expectation == null) {
            return;
        }
        ListContext context = session.listed.get(expectation.atlasId());
        if (context != null && preparations != null) {
            stitched(session, context, expectation, atlasLocation, preparations);
        }
        // Atlases are stitched at the same time: only whoever takes the last one off the list has the results of all.
        synchronized (session) {
            session.expected.remove(atlasLocation);
            session.listed.remove(expectation.atlasId());
            if (!session.expected.isEmpty() || session.reports.isEmpty()) {
                return;
            }
        }
        finish(session, session.reports.get(0).graph());
    }

    private static void finish(Session session, AssetWalk.Graph graph) {
        AssetTrace trace = graph.trace;
        Background.execute(() -> {
            if (!graph.cached && trace == null) {
                PruneCache.write(new PruneCache.Data(graph.fingerprint, graph.prunedModels, session.prunable, graph.removedTextures, session.kept));
            }
            writeReport(session.reports, graph, trace);
        });
        graph.release();
        if (current == session) {
            current = null;
        }
    }

    private static void stitched(Session session, ListContext context, Expectation expectation, ResourceLocation atlasLocation,
                                 SpriteLoader.Preparations preparations) {
        context.pruned.keySet().removeAll(preparations.regions().keySet());
        TEXTURES_LISTED.addAndGet(context.listed);
        TEXTURES_PRUNED.addAndGet(context.pruned.size());
        AssetWalk.Graph graph = context.graph;
        Set<ResourceLocation> removed = new HashSet<>(context.pruned.keySet());
        removed.retainAll(graph.removedTextures);
        if (context.pruned.isEmpty()) {
            LOGGER.info("[Silicium] Asset pruning: all {} folder textures of the {} atlas are in use", context.listed, context.atlasId);
        } else {
            PrunedAtlas state = new PrunedAtlas(context.atlasId, atlasLocation, preparations, context.pruned, expectation.loader(), graph.fingerprint);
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
        Set<ResourceLocation> learned = context.learned.textures(context.atlasId);
        learned.retainAll(preparations.regions().keySet());
        WATCHED.addAll(learned);
        Set<ResourceLocation> prunable = new HashSet<>(context.pruned.keySet());
        prunable.addAll(context.keptForNow.keySet());
        Map<ResourceLocation, ImageSize> sizes = new HashMap<>();
        prunable.forEach(id -> sizes.put(id, context.sizes.getOrDefault(id, ImageSize.UNKNOWN)));
        if (graph.cachedKept != null) {
            graph.cachedKept.getOrDefault(context.atlasId, Map.of()).forEach(context.kept::putIfAbsent);
        }
        Map<ResourceLocation, String> kept = new TreeMap<>(context.kept);
        kept.keySet().removeAll(context.keptForNow.keySet());
        Report report = new Report(graph, context.atlasId, context.listed, preparations.regions().size(), prunable, Set.copyOf(context.pruned.keySet()), removed,
                context.kept, context.keptForNow.keySet());
        synchronized (session) {
            session.reports.add(report);
            session.prunable.put(context.atlasId, sizes);
            session.kept.put(context.atlasId, kept);
        }
    }

    public static boolean anythingLeftOut(TextureAtlas atlas) {
        return (Object) atlas instanceof PrunedAtlas.Host host && host.silicium$pruned() != null;
    }

    static void restored(ResourceLocation atlasId, ResourceLocation texture, boolean remember) {
        if (selfTesting) {
            return;
        }
        if (remember) {
            LearnedAssets.get().texture(atlasId, texture);
        }
        //? if bakery {
        Object model = BakeContext.current();
        //?} else {
        /*Object model = null;
        *///?}
        Restored reason = new Restored(Requester.describe() + (remember ? "" : " (not remembered: no such item is registered)"), model);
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
        ListContext context = contextOf(atlasLocation);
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
            String problem = PruneHooks.problem(TextureAtlas.class, SpriteLoader.class);
            if (problem != null) {
                return problem;
            }
            TextureAtlas atlas = Game.atlas(PRUNABLE.get(0));
            try {
                atlas.getSprite(PROBE);
            } catch (IllegalStateException e) {
                // The atlas is empty before the first load; the hook runs before the game notices
            }
            if (!PROBED[0]) {
                return "the TextureAtlas.getSprite hook is not active";
            }
            SpriteLoader.Preparations empty = new SpriteLoader.Preparations(0, 0, 0, null, Map.of(), CompletableFuture.completedFuture(null));
            //? if >=1.21.11 {
            /*empty.getSprite(PROBE);
            *///?} else {
            new AtlasSet.StitchResult(atlas, empty).getSprite(PROBE);
            //?}
            if (!PROBED[1]) {
                return "the hook for lookups in a stitched atlas is not active";
            }
            //? if >=26.1 {
            /*Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, PROBE));
            *///?} elif >=1.21.11 {
            /*Minecraft.getInstance().getAtlasManager().get(new Material(TextureAtlas.LOCATION_BLOCKS, PROBE));
            *///?} else {
            PROBED[2] = true;
            //?}
            return PROBED[2] ? null : "the AtlasManager.get hook is not active";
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

    // For what outlives the reload.
    public static ResourceManager unfiltered(ResourceManager resources) {
        return resources instanceof FilteredResourceManager filtered ? filtered.delegate() : resources;
    }

    static FilteredResourceManager filteredFor(ResourceManager resources) {
        if (resources instanceof FilteredResourceManager filtered) {
            return filtered;
        }
        Session session = current;
        return session != null && session.resources == resources ? session.filtered : null;
    }

    static void parsedOnDemand() {
        FILES_ON_DEMAND.incrementAndGet();
    }

    //? if bakery {
    public static CompletableFuture<Map<ResourceLocation, BlockModel>> lazyModels(
            CompletableFuture<Map<ResourceLocation, BlockModel>> original, ResourceManager resources) {
        FilteredResourceManager filtered = filteredFor(resources);
        if (filtered == null) {
            return original;
        }
        filtered.modelsArmed.complete(true);
        return original.thenApply(map -> {
            // A map that reads on demand is wrapped although it is complete: see forgetResources.
            Set<ResourceLocation> unparsed = filtered.unparsedModels != null ? filtered.unparsedModels : Set.of();
            if (map == null || unparsed.isEmpty() && !readsOnDemand(map)) {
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

    private static boolean readsOnDemand(Map<?, ?> map) {
        return PartialResourceMap.readsOnDemand(map instanceof ReleasableResourceMap<?> releasable ? releasable.loadedMap() : map);
    }

    private static <V> Map<ResourceLocation, V> wrap(Map<ResourceLocation, V> map, java.util.function.UnaryOperator<Map<ResourceLocation, V>> partial) {
        if (map instanceof ReleasableResourceMap<V> releasable) {
            releasable.wrapLoaded(partial);
            return releasable;
        }
        return partial.apply(map);
    }
    //?}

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

    private record Report(AssetWalk.Graph graph, ResourceLocation atlasId, int listed, int sprites, Set<ResourceLocation> prunable, Set<ResourceLocation> pruned,
                          Set<ResourceLocation> removed, Map<ResourceLocation, String> kept, Set<ResourceLocation> keptForNow) {
    }

    private static void writeReport(List<Report> reports, AssetWalk.Graph graph, AssetTrace trace) {
        List<String> lines = new ArrayList<>();
        lines.add("Silicium asset pruning - last resource reload");
        lines.add("");
        for (Report report : reports) {
            lines.add("Atlas " + report.atlasId() + ": " + report.sprites() + " sprites. " + report.listed() + " textures were listed from folders; "
                    + report.pruned().size() + " of them were left out, nothing uses them.");
            if (!report.removed().isEmpty()) {
                lines.add(report.removed().size() + " of those belong to blocks and items Dominion Annihilator removed (marked with [removed]).");
            }
            lines.add(report.kept().size() + " textures no registered block or item uses are in the atlas all the same (listed below with the reason).");
        }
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
        for (Report report : reports) {
            lines.add("");
            lines.add("Textures left out of " + report.atlasId() + ":");
            TreeSet<String> sorted = new TreeSet<>();
            report.pruned().forEach(id -> sorted.add(report.removed().contains(id) ? id + " [removed]" : id.toString()));
            lines.addAll(sorted);
            lines.add("");
            lines.add("Textures of " + report.atlasId() + " kept although no registered block or item uses them:");
            report.kept().forEach((id, reason) -> lines.add(id + " - " + reason));
        }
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
        Path file = Platform.gameDir().resolve("logs").resolve(name);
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

    public static List<String> selfTest() {
        List<String> lines = new ArrayList<>();
        for (ResourceLocation id : PRUNABLE) {
            TextureAtlas atlas = Game.atlas(id);
            PrunedAtlas state = (Object) atlas instanceof PrunedAtlas.Host host ? host.silicium$pruned() : null;
            lines.addAll(selfTest(state, atlas));
            String dump = System.getProperty("silicium.benchmark.dumpAtlases");
            if (dump != null) {
                lines.add(restoreAndDump(state, atlas, Path.of(dump)));
            }
        }
        return lines;
    }

    private static String restoreAndDump(PrunedAtlas state, TextureAtlas atlas, Path directory) {
        int restored = 0;
        selfTesting = true;
        try {
            if (state != null) {
                for (ResourceLocation id : new TreeSet<>(state.prunedTextures())) {
                    restored += state.lateSprite(id) != null ? 1 : 0;
                }
                state.flush();
            }
            Game.dump(atlas, directory);
            return "asset pruning: " + atlas.location() + " written to " + directory + " with " + restored + " restored textures";
        } catch (IOException e) {
            return "asset pruning: could not write " + atlas.location() + ": " + e;
        } finally {
            selfTesting = false;
        }
    }

    private static List<String> selfTest(PrunedAtlas state, TextureAtlas atlas) {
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
                state.flush();
                boolean ok = sprite != missing && sprite.contents().name().equals(id) && sprite.contents().width() > 0
                        && sprite == atlas.getSprite(id) && Game.sprites(atlas).contains(sprite)
                        && sprite.getU0() >= 0 && sprite.getU1() <= 1 && sprite.getV0() >= 0 && sprite.getV1() <= 1;
                if (!ok) {
                    failed++;
                    lines.add("asset pruning: FAILED to restore " + id + " (got " + sprite + ")");
                }
            }
            boolean unknownMissing = atlas.getSprite(ResourceLocation.fromNamespaceAndPath("silicium", "no_such_texture")) == missing;
            lines.add("asset pruning: " + (failed == 0 && unknownMissing ? "OK" : "FAILED") + " (" + state.atlasId() + ") - restored " + (checked - failed)
                    + " of " + checked + " left-out textures on demand, unknown texture gives the missing sprite: " + unknownMissing + ", "
                    + state.prunedTextures().size() + " left out, room for " + state.freeCells() + " more cells");
        } catch (Throwable t) {
            lines.add("asset pruning: FAILED - " + t);
        } finally {
            selfTesting = false;
        }
        return lines;
    }
}
