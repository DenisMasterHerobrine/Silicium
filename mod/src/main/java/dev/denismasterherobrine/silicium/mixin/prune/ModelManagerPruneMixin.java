package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelManager.class)
public abstract class ModelManagerPruneMixin {
    @Inject(method = "reload", at = @At("HEAD"))
    private void silicium$pruneBegin(PreparableReloadListener.PreparationBarrier barrier, ResourceManager resources, ProfilerFiller preparations,
                                     ProfilerFiller reload, Executor background, Executor game, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        AssetPruning.begin(resources);
    }

    @ModifyVariable(method = "loadBlockModels", at = @At("HEAD"), argsOnly = true)
    private static ResourceManager silicium$pruneModelListing(ResourceManager resources) {
        return AssetPruning.filteredManager(resources);
    }

    @ModifyReturnValue(method = "loadBlockModels", at = @At("RETURN"))
    private static CompletableFuture<Map<ResourceLocation, BlockModel>> silicium$pruneModelFiles(
            CompletableFuture<Map<ResourceLocation, BlockModel>> original, ResourceManager resources, Executor executor) {
        return AssetPruning.lazyModels(original, resources);
    }

    @ModifyVariable(method = "loadBlockStates", at = @At("HEAD"), argsOnly = true)
    private static ResourceManager silicium$pruneBlockStateListing(ResourceManager resources) {
        return AssetPruning.filteredManager(resources);
    }

    @ModifyReturnValue(method = "loadBlockStates", at = @At("RETURN"))
    private static CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> silicium$pruneBlockStateFiles(
            CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> original, ResourceManager resources, Executor executor) {
        return AssetPruning.lazyBlockStates(original, resources);
    }
}
