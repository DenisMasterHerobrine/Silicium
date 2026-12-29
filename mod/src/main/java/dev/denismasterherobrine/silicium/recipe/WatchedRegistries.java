package dev.denismasterherobrine.silicium.recipe;

import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;

// Notices when somebody asks for a registry that belongs to a world (enchantments, trims...): server and client each have their own.
final class WatchedRegistries implements RegistryAccess {
    private final RegistryAccess registries;
    private volatile boolean askedForWorld;

    WatchedRegistries(RegistryAccess registries) {
        this.registries = registries;
    }

    boolean askedForWorld() {
        return this.askedForWorld;
    }

    private <E> Optional<Registry<E>> watched(ResourceKey<? extends Registry<? extends E>> key, Optional<Registry<E>> found) {
        if (found.isEmpty() || BuiltInRegistries.REGISTRY.stream().noneMatch(builtIn -> builtIn == (Object) found.get())) {
            this.askedForWorld = true;
        }
        return found;
    }

    @Override
    //? if >=1.21.2 {
    /*public <E> Optional<Registry<E>> lookup(ResourceKey<? extends Registry<? extends E>> key) {
        return this.watched(key, this.registries.lookup(key));
    }
    *///?} else {
    public <E> Optional<Registry<E>> registry(ResourceKey<? extends Registry<? extends E>> key) {
        return this.watched(key, this.registries.registry(key));
    }
    //?}

    @Override
    public Stream<RegistryEntry<?>> registries() {
        return this.registries.registries();
    }
}
