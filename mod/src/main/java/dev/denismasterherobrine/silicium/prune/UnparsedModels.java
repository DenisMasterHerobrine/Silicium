package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.mixin.prune.ModelFilesAccess;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

// Since 1.21.4: the model files left unparsed, back in the map as entries parsed on demand. The map has names of models, not of files.
public final class UnparsedModels {
    private UnparsedModels() {
    }

    public static CompletableFuture<Map<ResourceLocation, UnbakedModel>> complete(CompletableFuture<Map<ResourceLocation, UnbakedModel>> original,
                                                                                  ResourceManager resources) {
        FilteredResourceManager filtered = AssetPruning.filteredFor(resources);
        if (filtered == null) {
            return original;
        }
        filtered.modelsArmed.complete(true);
        return original.thenApply(map -> {
            Set<ResourceLocation> unparsed = filtered.unparsedModels;
            if (map == null || unparsed == null || unparsed.isEmpty()) {
                return map;
            }
            ResourceManager real = filtered.delegate();
            return new PartialResourceMap<>("model", map, names(unparsed), names(LearnedAssets.get().models()), name -> parse(real, name), name -> {
                if (unparsed.contains(file(name))) {
                    AssetPruning.parsedOnDemand();
                }
                LearnedAssets.get().model(file(name));
            });
        });
    }

    private static Set<ResourceLocation> names(Set<ResourceLocation> files) {
        Set<ResourceLocation> names = new HashSet<>();
        for (ResourceLocation file : files) {
            names.add(file.withPath(path -> path.substring("models/".length(), path.length() - ".json".length())));
        }
        return names;
    }

    private static ResourceLocation file(ResourceLocation name) {
        return name.withPath(path -> "models/" + path + ".json");
    }

    // The game's own loading, with one file to find: loaders and mods change how a model is read.
    private static UnbakedModel parse(ResourceManager resources, ResourceLocation name) {
        ResourceLocation file = file(name);
        Resource resource = resources.getResource(file).orElse(null);
        return resource == null ? null : ModelFilesAccess.silicium$pruneLoad(new OneFile(resources, file, resource), Runnable::run).join().get(name);
    }

    private record OneFile(ResourceManager all, ResourceLocation file, Resource resource) implements ResourceManager {
        @Override
        //? if >=26.3 {
        /*public Map<ResourceLocation, Resource> listResources(String path, ResourceManager.Selector filter) {
        *///?} else {
        public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
        //?}
            return Map.of(this.file, this.resource);
        }

        @Override
        //? if >=26.3 {
        /*public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, ResourceManager.Selector filter) {
        *///?} else {
        public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
        //?}
            return Map.of(this.file, List.of(this.resource));
        }

        @Override
        public Set<String> getNamespaces() {
            return this.all.getNamespaces();
        }

        @Override
        public List<Resource> getResourceStack(ResourceLocation location) {
            return this.all.getResourceStack(location);
        }

        @Override
        public Stream<PackResources> listPacks() {
            return this.all.listPacks();
        }

        @Override
        public Optional<Resource> getResource(ResourceLocation location) {
            return this.all.getResource(location);
        }
    }
}
