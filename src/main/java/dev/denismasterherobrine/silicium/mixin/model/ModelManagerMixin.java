package dev.denismasterherobrine.silicium.mixin.model;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.model.ModelLoadingData;
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelManager.class)
public abstract class ModelManagerMixin {
    @Shadow
    private ModelBakery modelBakery;

    // Not a cancelling @Inject: that would skip other mods' return hooks.
    @ModifyReturnValue(method = "loadBlockModels", at = @At("RETURN"))
    private static CompletableFuture<Map<ResourceLocation, BlockModel>> silicium$wrapModelFiles(
            CompletableFuture<Map<ResourceLocation, BlockModel>> original, ResourceManager resources, Executor executor) {
        return original.thenApply(map -> ModelLoadingData.wrapModelFiles(map, resources));
    }

    @ModifyReturnValue(method = "loadBlockStates", at = @At("RETURN"))
    private static CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> silicium$wrapBlockStateFiles(
            CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> original,
            ResourceManager resources, Executor executor) {
        return original.thenApply(map -> ModelLoadingData.wrapBlockStateFiles(map, resources));
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void silicium$afterApply(CallbackInfo ci) {
        ModelTrimmer.schedule(this.modelBakery);
    }
}
