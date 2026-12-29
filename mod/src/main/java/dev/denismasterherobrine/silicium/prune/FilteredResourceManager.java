package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.mixin.prune.BlockStateDefinitionsAccess;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

final class FilteredResourceManager implements ResourceManager {
    private static final long ARM_TIMEOUT_SECONDS = 2;

    private final ResourceManager delegate;
    private final AssetPruning.Session session;
    final CompletableFuture<Boolean> modelsArmed = new CompletableFuture<>();
    final CompletableFuture<Boolean> blockStatesArmed = new CompletableFuture<>();
    volatile Set<ResourceLocation> unparsedModels;
    volatile Set<ResourceLocation> unparsedBlockStates;

    FilteredResourceManager(ResourceManager delegate, AssetPruning.Session session) {
        this.delegate = delegate;
        this.session = session;
    }

    ResourceManager delegate() {
        return this.delegate;
    }

    private static boolean leavesOut() {
        // Fabric's model loading API goes through all models: whatever is left out would be parsed right after.
        //? if fabric && >=1.21.11 {
        /*return !HiddenContent.bakesOnDemand() && !Platform.modLoaded("fabric-model-loading-api-v1");
        *///?} else {
        return !HiddenContent.bakesOnDemand();
        //?}
    }

    private static boolean armed(CompletableFuture<Boolean> armed) {
        try {
            return armed.get(ARM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    //? if >=26.3 {
    /*public Map<ResourceLocation, Resource> listResources(String path, ResourceManager.Selector filter) {
    *///?} else {
    public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
    //?}
        // With dynamic resources no model file is parsed before it is needed: there is nothing to leave out.
        if (!"models".equals(path) || this.unparsedModels != null || !leavesOut() || !armed(this.modelsArmed)) {
            return this.delegate.listResources(path, filter);
        }
        AssetWalk.Graph graph = this.session.awaitGraph();
        if (graph == null) {
            return this.delegate.listResources(path, filter);
        }
        Map<ResourceLocation, Resource> all = graph.takeModelListing();
        if (all == null) {
            all = this.delegate.listResources(path, filter);
        }
        Set<ResourceLocation> pruned = graph.prunedModels;
        if (pruned.isEmpty()) {
            return all;
        }
        Map<ResourceLocation, Resource> reached = new HashMap<>(all.size());
        Set<ResourceLocation> unparsed = new HashSet<>();
        for (Map.Entry<ResourceLocation, Resource> entry : all.entrySet()) {
            if (pruned.contains(entry.getKey())) {
                unparsed.add(entry.getKey());
            } else {
                reached.put(entry.getKey(), entry.getValue());
            }
        }
        this.unparsedModels = unparsed;
        AssetPruning.countModels(all.size(), unparsed.size());
        return reached;
    }

    @Override
    //? if >=26.3 {
    /*public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, ResourceManager.Selector filter) {
    *///?} else {
    public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
    //?}
        //? if bakery {
        Map<ResourceLocation, List<Resource>> all = this.delegate.listResourceStacks(path, filter);
        if (!"blockstates".equals(path) || this.unparsedBlockStates != null || !armed(this.blockStatesArmed)
                || this.session.awaitGraph() == null) {
            return all;
        }
        Set<ResourceLocation> used = new HashSet<>(BuiltInRegistries.BLOCK.keySet());
        used.addAll(BlockStateDefinitionsAccess.silicium$pruneStaticDefinitions().keySet());
        Map<ResourceLocation, List<Resource>> reached = new HashMap<>(all.size());
        Set<ResourceLocation> unparsed = new HashSet<>();
        for (Map.Entry<ResourceLocation, List<Resource>> entry : all.entrySet()) {
            String file = entry.getKey().getPath();
            boolean known = file.startsWith("blockstates/") && file.endsWith(".json")
                    && used.contains(entry.getKey().withPath(file.substring("blockstates/".length(), file.length() - ".json".length())));
            if (known) {
                reached.put(entry.getKey(), entry.getValue());
            } else {
                unparsed.add(entry.getKey());
            }
        }
        this.unparsedBlockStates = unparsed;
        AssetPruning.countBlockStates(all.size(), unparsed.size());
        return reached;
        //?} else {
        /*return this.delegate.listResourceStacks(path, filter);
        *///?}
    }

    @Override
    public Set<String> getNamespaces() {
        return this.delegate.getNamespaces();
    }

    @Override
    public List<Resource> getResourceStack(ResourceLocation location) {
        return this.delegate.getResourceStack(location);
    }

    @Override
    public Stream<PackResources> listPacks() {
        return this.delegate.listPacks();
    }

    @Override
    public Optional<Resource> getResource(ResourceLocation location) {
        return this.delegate.getResource(location);
    }
}
