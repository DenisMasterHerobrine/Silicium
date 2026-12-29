package dev.denismasterherobrine.silicium.mixin.texture;

import com.mojang.blaze3d.platform.NativeImage;
import dev.denismasterherobrine.silicium.texture.CompressedPixels;
import dev.denismasterherobrine.silicium.texture.ImageEviction;
import dev.denismasterherobrine.silicium.texture.SiliciumImage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = NativeImage.class, priority = 2000)
public abstract class NativeImageMixin implements SiliciumImage {
    @Shadow
    private long pixels;

    @Shadow
    @Final
    private long size;

    @Shadow
    @Final
    private boolean useStbFree;

    @Unique
    private volatile int silicium$stateField;

    @Unique
    private volatile CompressedPixels silicium$evictedField;

    @Unique
    private boolean silicium$nmemOwnedField;

    @Override
    public long silicium$rawPixels() {
        return this.pixels;
    }

    @Override
    public void silicium$setRawPixels(long pixels) {
        this.pixels = pixels;
    }

    @Override
    public long silicium$size() {
        return this.size;
    }

    @Override
    public boolean silicium$useStbFree() {
        return this.useStbFree;
    }

    @Override
    public int silicium$state() {
        return this.silicium$stateField;
    }

    @Override
    public void silicium$setState(int state) {
        this.silicium$stateField = state;
    }

    @Override
    public CompressedPixels silicium$evicted() {
        return this.silicium$evictedField;
    }

    @Override
    public void silicium$setEvicted(CompressedPixels data) {
        this.silicium$evictedField = data;
    }

    @Override
    public boolean silicium$nmemOwned() {
        return this.silicium$nmemOwnedField;
    }

    @Override
    public void silicium$setNmemOwned(boolean owned) {
        this.silicium$nmemOwnedField = owned;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void silicium$onClose(CallbackInfo ci) {
        ImageEviction.onClose((NativeImage) (Object) this);
    }
}
