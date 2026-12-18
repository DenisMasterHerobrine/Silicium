package dev.denismasterherobrine.silicium.mixin.gltexture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.denismasterherobrine.silicium.atlas.TextureClear;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureUtil.class)
public abstract class TextureUtilMixin {
    @Inject(method = "prepareImage(Lcom/mojang/blaze3d/platform/NativeImage$InternalGlFormat;IIII)V", at = @At("TAIL"))
    private static void silicium$clear(NativeImage.InternalGlFormat format, int texture, int lastLevel, int width, int height, CallbackInfo ci) {
        TextureClear.created(texture, lastLevel, width, height);
    }
}
