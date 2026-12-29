package dev.denismasterherobrine.silicium.mixin.prune;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ModelManager.class)
public interface ModelFilesAccess {
    @Invoker("loadBlockModels")
    static CompletableFuture<Map<ResourceLocation, UnbakedModel>> silicium$pruneLoad(ResourceManager resources, Executor executor) {
        throw new AssertionError();
    }
}
