package dev.denismasterherobrine.silicium.mixin.atlas;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderMixin {
    @Shadow
    @Final
    private ResourceLocation location;

    @WrapOperation(method = "stitch", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/Stitcher;getWidth()I"))
    private int silicium$trimmedWidth(Stitcher<?> stitcher, Operation<Integer> original) {
        return AtlasTrim.side(this.location, original.call(stitcher));
    }

    @WrapOperation(method = "stitch", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/Stitcher;getHeight()I"))
    private int silicium$trimmedHeight(Stitcher<?> stitcher, Operation<Integer> original) {
        return AtlasTrim.side(this.location, original.call(stitcher));
    }
}
