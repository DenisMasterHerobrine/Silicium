package dev.denismasterherobrine.silicium.prune;

import com.google.gson.stream.JsonReader;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.prune.BlockStateDefinitionsAccess;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Fluid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//? if bakery {
import dev.denismasterherobrine.silicium.compat.annihilator.AnnihilatorCompat;
//?}
//? if neoforge && <26.1 {
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidType;
//?}

final class AssetWalk {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String[] SPECIAL_ITEM_MODELS = {"item/trident_in_hand", "item/spyglass_in_hand"};

    private enum Names {
        MODEL, TEXTURE, ANY
    }

    static final class Graph {
        final String fingerprint;
        final boolean cached;
        final Set<ResourceLocation> prunedModels;
        final Set<ResourceLocation> removedTextures;
        final Map<ResourceLocation, Map<ResourceLocation, ImageSize>> cachedTextures;
        final Map<ResourceLocation, Map<ResourceLocation, String>> cachedKept;
        volatile Set<String> referenced;
        volatile CodeStrings code;
        volatile AssetTrace trace;
        final int hiddenContent;
        final int modelFiles;
        final long millis;
        private volatile Map<ResourceLocation, Resource> modelListing;

        Graph(String fingerprint, PruneCache.Data cache, Set<ResourceLocation> prunedModels, long millis) {
            this.fingerprint = fingerprint;
            this.cached = true;
            this.prunedModels = prunedModels;
            this.removedTextures = cache.removedTextures();
            this.cachedTextures = cache.prunedTextures();
            this.cachedKept = cache.keptTextures();
            this.hiddenContent = 0;
            this.modelFiles = 0;
            this.millis = millis;
        }

        Graph(String fingerprint, AssetWalk walk, Set<ResourceLocation> prunedModels, Set<ResourceLocation> removedTextures, CodeStrings code,
              int hiddenContent, long millis) {
            this.fingerprint = fingerprint;
            this.cached = false;
            this.prunedModels = prunedModels;
            this.removedTextures = removedTextures;
            this.cachedTextures = null;
            this.cachedKept = null;
            this.referenced = walk.textures;
            this.code = code;
            this.trace = walk.trace;
            this.modelListing = walk.models;
            this.hiddenContent = hiddenContent;
            this.modelFiles = walk.models.size();
            this.millis = millis;
        }

        void release() {
            this.referenced = null;
            this.code = null;
            this.trace = null;
            this.modelListing = null;
        }

        Map<ResourceLocation, Resource> takeModelListing() {
            Map<ResourceLocation, Resource> listing = this.modelListing;
            this.modelListing = null;
            return listing;
        }
    }

    private final ResourceManager resources;
    private final Map<ResourceLocation, Resource> models;
    private final Set<ResourceLocation> reachedBefore;
    private final AssetTrace trace;
    private final Set<ResourceLocation> visited = ConcurrentHashMap.newKeySet(1 << 16);
    private final Set<String> textures = ConcurrentHashMap.newKeySet(1 << 16);
    private final Set<String> modelNames = ConcurrentHashMap.newKeySet(1 << 16);

    private AssetWalk(ResourceManager resources, Map<ResourceLocation, Resource> models, Set<ResourceLocation> reachedBefore, AssetTrace trace) {
        this.resources = resources;
        this.models = models;
        this.reachedBefore = reachedBefore;
        this.trace = trace;
    }

    static Graph run(ResourceManager resources) throws Exception {
        if (!FeatureManager.isEnabled(Feature.ASSET_PRUNING)) {
            return null;
        }
        long start = System.nanoTime();
        Set<ResourceLocation> hidden = HiddenContent.collect();
        String fingerprint = PruneCache.fingerprint(resources, hidden);
        LearnedAssets learned = LearnedAssets.get();
        AssetTrace trace = AssetTrace.create();
        PruneCache.Data cache = trace == null ? PruneCache.read() : null;
        if (cache != null && cache.fingerprint().equals(fingerprint)) {
            Set<ResourceLocation> prunedModels = new HashSet<>(cache.prunedModels());
            prunedModels.removeAll(learned.models());
            return new Graph(fingerprint, cache, prunedModels, (System.nanoTime() - start) / 1_000_000L);
        }
        if (cache != null) {
            LOGGER.info("[Silicium] Asset pruning: walking the pack again, these changed since the last walk: {}",
                    PruneCache.changes(cache.fingerprint(), fingerprint));
        }
        int threads = Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 2, 12);
        AtomicInteger threadId = new AtomicInteger();
        ForkJoinPool pool = new ForkJoinPool(threads, p -> {
            ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            thread.setName("Silicium Assets #" + threadId.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }, null, false);
        try {
            return pool.submit(() -> walk(resources, fingerprint, learned, hidden, trace, start)).get();
        } finally {
            pool.shutdown();
        }
    }

    private static Graph walk(ResourceManager resources, String fingerprint, LearnedAssets learned, Set<ResourceLocation> hidden, AssetTrace trace,
                              long start) {
        ForkJoinTask<CodeStrings> codeTask = ForkJoinTask.adapt(() -> CodeStrings.collect(resources.getNamespaces())).fork();
        ForkJoinTask<Map<ResourceLocation, List<Resource>>> statesTask = ForkJoinTask.adapt(
                () -> resources.listResourceStacks("blockstates", file -> file.getPath().endsWith(".json"))).fork();
        //? if >=1.21.4 {
        /*ForkJoinTask<Map<ResourceLocation, Resource>> itemsTask = ForkJoinTask.adapt(
                () -> resources.listResources("items", file -> file.getPath().endsWith(".json"))).fork();
        *///?}
        Map<ResourceLocation, Resource> models = resources.listResources("models", file -> file.getPath().endsWith(".json"));
        Map<ResourceLocation, List<Resource>> states = statesTask.join();
        CodeStrings code = codeTask.join();
        //? if bakery {
        Set<ResourceLocation> removedBlocks = AnnihilatorCompat.removedBlocks();
        Set<ResourceLocation> removedItems = AnnihilatorCompat.removedItems();
        //?} else {
        /*Set<ResourceLocation> removedBlocks = Set.of();
        Set<ResourceLocation> removedItems = Set.of();
        *///?}
        AssetWalk walk = new AssetWalk(resources, models, Set.of(), trace);

        Map<ResourceLocation, StateDefinition<Block, BlockState>> definitions = new HashMap<>(BlockStateDefinitionsAccess.silicium$pruneStaticDefinitions());
        BuiltInRegistries.BLOCK.forEach(block -> definitions.put(BuiltInRegistries.BLOCK.getKey(block), block.getStateDefinition()));
        definitions.keySet().removeAll(hidden);
        AtomicInteger overridden = new AtomicInteger();
        List<ResourceLocation> frontier = new ArrayList<>(walk.scanBlockStates(definitions, states, overridden));
        int stateFiles = 0;
        for (ResourceLocation id : definitions.keySet()) {
            stateFiles += states.getOrDefault(blockStateFile(id), List.of()).size();
        }

        // Since 1.21.4 any stack can name any of the definitions in the items folder, whatever is registered.
        //? if >=1.21.4 {
        /*Map<ResourceLocation, Resource> items = new HashMap<>(itemsTask.join());
        hidden.forEach(item -> items.remove(item.withPath(path -> "items/" + path + ".json")));
        frontier.addAll(walk.scanItems(items));
        *///?} else {
        for (ResourceLocation item : BuiltInRegistries.ITEM.keySet()) {
            if (!hidden.contains(item)) {
                walk.root(itemModelFile(item), "item " + item, frontier);
            }
        }
        for (String special : SPECIAL_ITEM_MODELS) {
            walk.root(ResourceLocation.withDefaultNamespace("models/" + special + ".json"), "the game itself", frontier);
        }
        //?}
        for (ResourceLocation model : learned.models()) {
            walk.root(model, "an earlier session", frontier);
        }
        Set<ResourceLocation> removedModels = new HashSet<>();
        removedItems.forEach(item -> removedModels.add(itemModelFile(item)));
        int byCode = 0;
        for (ResourceLocation file : models.keySet()) {
            String path = file.getPath();
            if (walk.visited.contains(file) || removedModels.contains(file) || path.length() <= "models/.json".length()) {
                continue;
            }
            String source = code.namedBy(file.getNamespace(), path.substring("models/".length(), path.length() - ".json".length()));
            if (source != null) {
                walk.root(file, "the code of " + source, frontier);
                byCode++;
            }
        }
        walk.follow(frontier);
        walk.fluids();

        Set<ResourceLocation> pruned = new HashSet<>();
        for (ResourceLocation file : models.keySet()) {
            if (!walk.visited.contains(file)) {
                pruned.add(file);
            }
        }
        Set<ResourceLocation> removedTextures = removedTextures(walk, states, removedBlocks, removedModels);
        long millis = (System.nanoTime() - start) / 1_000_000L;
        LOGGER.info("[Silicium] Asset pruning: walked {} of {} model files from {} blockstate files ({} more are overridden by resource packs) "
                        + "and {} items in {} ms ({} more models named in code, {} names in code, {} textures named in files{}{})",
                walk.visited.size(), models.size(), stateFiles - overridden.get(), overridden.get(), BuiltInRegistries.ITEM.size(), millis, byCode,
                code.size(), walk.textures.size(),
                hidden.isEmpty() ? "" : ", " + hidden.size() + " blocks and items not offered in this pack",
                removedTextures.isEmpty() ? "" : ", " + removedTextures.size() + " textures only removed content names");
        return new Graph(fingerprint, walk, pruned, removedTextures, code, hidden.size(), millis);
    }

    private static Set<ResourceLocation> removedTextures(AssetWalk walk, Map<ResourceLocation, List<Resource>> states,
                                                         Set<ResourceLocation> removedBlocks, Set<ResourceLocation> removedModels) {
        if (removedBlocks.isEmpty() && removedModels.isEmpty()) {
            return Set.of();
        }
        AssetWalk removed = new AssetWalk(walk.resources, walk.models, walk.visited, null);
        Map<ResourceLocation, StateDefinition<Block, BlockState>> definitions = new HashMap<>();
        removedBlocks.forEach(block -> definitions.put(block, null));
        List<ResourceLocation> frontier = new ArrayList<>(removed.scanBlockStates(definitions, states, new AtomicInteger()));
        removedModels.forEach(model -> removed.root(model, null, frontier));
        removed.follow(frontier);
        Set<ResourceLocation> textures = new HashSet<>();
        for (String name : removed.textures) {
            ResourceLocation texture = walk.textures.contains(name) ? null : ResourceLocation.tryParse(name);
            if (texture != null) {
                textures.add(texture);
            }
        }
        return textures;
    }

    static ResourceLocation blockStateFile(ResourceLocation block) {
        return block.withPath(path -> "blockstates/" + path + ".json");
    }

    static ResourceLocation itemModelFile(ResourceLocation item) {
        return item.withPath(path -> "models/item/" + path + ".json");
    }

    private void root(ResourceLocation file, String reason, List<ResourceLocation> frontier) {
        if (this.models.containsKey(file) && !this.reachedBefore.contains(file) && this.visited.add(file)) {
            if (this.trace != null) {
                this.trace.model(file, reason);
            }
            frontier.add(file);
        }
    }

    private List<ResourceLocation> scanBlockStates(Map<ResourceLocation, StateDefinition<Block, BlockState>> definitions,
                                                   Map<ResourceLocation, List<Resource>> states, AtomicInteger overridden) {
        return List.copyOf(definitions.entrySet()).parallelStream().<ResourceLocation>mapMulti((entry, out) -> {
            List<Resource> stack = states.get(blockStateFile(entry.getKey()));
            if (stack == null) {
                return;
            }
            List<Resource> reached = BlockStateStacks.reached(stack, entry.getValue());
            overridden.addAndGet(stack.size() - reached.size());
            List<ResourceLocation> found = new ArrayList<>();
            for (Resource resource : reached) {
                this.scan(resource, "blockstate of " + entry.getKey(), found);
            }
            found.forEach(out);
        }).toList();
    }

    private List<ResourceLocation> scanItems(Map<ResourceLocation, Resource> items) {
        return List.copyOf(items.entrySet()).parallelStream().<ResourceLocation>mapMulti((entry, out) -> {
            List<ResourceLocation> found = new ArrayList<>();
            this.scan(entry.getValue(), "item definition " + entry.getKey(), found);
            found.forEach(out);
        }).toList();
    }

    private void follow(List<ResourceLocation> frontier) {
        while (!frontier.isEmpty()) {
            frontier = frontier.parallelStream().<ResourceLocation>mapMulti((file, out) -> {
                Resource resource = this.models.get(file);
                if (resource != null) {
                    List<ResourceLocation> found = new ArrayList<>();
                    this.scan(resource, this.trace != null ? file.toString() : null, found);
                    found.forEach(out);
                }
            }).toList();
        }
    }

    // Fabric's fluids, and all since 26.1, have their textures in code: named there, or asked for while the models are baked.
    //? if !neoforge || >=26.1 {
    /*private void fluids() {
    }
    *///?} else {
    private void fluids() {
        Set<FluidType> types = new HashSet<>();
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            try {
                types.add(fluid.getFluidType());
            } catch (Throwable t) {
                LOGGER.debug("[Silicium] Asset pruning: could not ask fluid {} for its type", fluid, t);
            }
        }
        for (FluidType type : types) {
            try {
                IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(type);
                for (ResourceLocation texture : new ResourceLocation[]{extensions.getStillTexture(), extensions.getFlowingTexture(), extensions.getOverlayTexture()}) {
                    if (texture != null) {
                        this.texture(texture.toString(), "a fluid");
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("[Silicium] Asset pruning: could not ask fluid type {} for its textures", type, t);
            }
        }
    }
    //?}

    private void texture(String name, String reason) {
        this.textures.add(name);
        if (this.trace != null) {
            this.trace.texture(name, reason);
        }
    }

    private void scan(Resource resource, String source, List<ResourceLocation> found) {
        try (JsonReader reader = new JsonReader(resource.openAsReader())) {
            reader.setLenient(true);
            this.value(reader, Names.ANY, source, found);
        } catch (Exception e) {
            // A broken file: the game reports it when it loads it. Nothing it names can be told.
        }
    }

    private void value(JsonReader reader, Names names, String source, List<ResourceLocation> found) throws IOException {
        switch (reader.peek()) {
            case BEGIN_ARRAY -> {
                reader.beginArray();
                while (reader.hasNext()) {
                    this.value(reader, names, source, found);
                }
                reader.endArray();
            }
            case BEGIN_OBJECT -> {
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    Names inner = names == Names.TEXTURE ? Names.TEXTURE : switch (key) {
                        case "parent", "model" -> Names.MODEL;
                        case "textures" -> Names.TEXTURE;
                        default -> Names.ANY;
                    };
                    this.value(reader, inner, source, found);
                }
                reader.endObject();
            }
            case STRING -> this.reference(reader.nextString(), names, source, found);
            default -> reader.skipValue();
        }
    }

    private void reference(String value, Names names, String source, List<ResourceLocation> found) {
        int length = value.length();
        if (length == 0 || length > 256 || value.charAt(0) == '#') {
            return;
        }
        int colon = value.indexOf(':');
        String full = colon >= 0 ? value : "minecraft:" + value;
        boolean newModel = names != Names.TEXTURE && this.modelNames.add(full);
        boolean newTexture = names != Names.MODEL && !this.textures.contains(full);
        if (!newModel && !newTexture) {
            return;
        }
        String namespace = colon >= 0 ? value.substring(0, colon) : "minecraft";
        String path = value.substring(colon + 1);
        if (path.isEmpty() || !ResourceLocation.isValidNamespace(namespace) || !ResourceLocation.isValidPath(path)) {
            return;
        }
        if (newTexture) {
            this.texture(full, source);
        }
        if (newModel) {
            ResourceLocation model = ResourceLocation.fromNamespaceAndPath(namespace, "models/" + path + ".json");
            if (this.models.containsKey(model)) {
                if (!this.reachedBefore.contains(model) && this.visited.add(model)) {
                    if (this.trace != null) {
                        this.trace.model(model, source);
                    }
                    found.add(model);
                }
            } else if (names == Names.MODEL) {
                this.texture(full, source);
            }
        }
        if (path.endsWith(".obj")) {
            this.objTextures(ResourceLocation.fromNamespaceAndPath(namespace, path), source);
        } else if (path.endsWith(".mtl")) {
            this.materialTextures(ResourceLocation.fromNamespaceAndPath(namespace, path), source);
        }
    }

    private void objTextures(ResourceLocation objFile, String source) {
        Resource resource = this.resources.getResource(objFile).orElse(null);
        if (resource == null) {
            return;
        }
        String directory = objFile.getPath().substring(0, objFile.getPath().lastIndexOf('/') + 1);
        try (BufferedReader reader = resource.openAsReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("mtllib ")) {
                    String library = line.substring("mtllib ".length()).trim();
                    ResourceLocation location = library.contains(":") ? ResourceLocation.tryParse(library)
                            : ResourceLocation.tryBuild(objFile.getNamespace(), directory + library);
                    if (location != null) {
                        this.materialTextures(location, source);
                    }
                } else if (line.startsWith("v ") || line.startsWith("f ")) {
                    break;
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[Silicium] Asset pruning: could not read OBJ model {}", objFile, e);
        }
    }

    private void materialTextures(ResourceLocation materialFile, String source) {
        Resource resource = this.resources.getResource(materialFile).orElse(null);
        if (resource == null) {
            return;
        }
        try (BufferedReader reader = resource.openAsReader()) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("map_")) {
                    String[] parts = line.split("\\s+");
                    ResourceLocation texture = ResourceLocation.tryParse(parts[parts.length - 1]);
                    if (texture != null) {
                        this.texture(texture.toString(), source);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[Silicium] Asset pruning: could not read material file {}", materialFile, e);
        }
    }
}
