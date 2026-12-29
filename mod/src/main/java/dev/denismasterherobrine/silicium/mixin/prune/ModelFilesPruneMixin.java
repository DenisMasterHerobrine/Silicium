package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.UnparsedModels;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// ModelManagerPruneMixin for Minecraft 1.21.4 and later.
@Mixin(ModelManager.class)
public abstract class ModelFilesPruneMixin {
    //? if >=1.21.11 {
    /*@Inject(method = "reload", at = @At("HEAD"))
    private void silicium$pruneBegin(PreparableReloadListener.SharedState state, Executor background, PreparableReloadListener.PreparationBarrier barrier,
                                     Executor game, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        AssetPruning.begin(state.resourceManager());
    }
    *///?} else {
    @Inject(method = "reload", at = @At("HEAD"))
    private void silicium$pruneBegin(PreparableReloadListener.PreparationBarrier barrier, ResourceManager resources, Executor background, Executor game,
                                     CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        AssetPruning.begin(resources);
    }
    //?}

    @ModifyVariable(method = "loadBlockModels", at = @At("HEAD"), argsOnly = true)
    private static ResourceManager silicium$pruneModelListing(ResourceManager resources) {
        return AssetPruning.filteredManager(resources);
    }

    @ModifyReturnValue(method = "loadBlockModels", at = @At("RETURN"))
    private static CompletableFuture<Map<ResourceLocation, UnbakedModel>> silicium$pruneModelFiles(
            CompletableFuture<Map<ResourceLocation, UnbakedModel>> original, ResourceManager resources, Executor executor) {
        return UnparsedModels.complete(original, resources);
    }
}
