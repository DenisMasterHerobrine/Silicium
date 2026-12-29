package dev.denismasterherobrine.silicium.mixin.atlas;

import org.spongepowered.asm.mixin.Unique;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
import java.util.List;
import net.minecraft.client.renderer.texture.Stitcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Stitcher.class)
public abstract class StitcherMixin<T extends Stitcher.Entry> {
    @Shadow
    private int storageX;

    @Shadow
    private int storageY;

    @Shadow
    @Final
    private int mipLevel;

    @Shadow
    @Final
    private List<Stitcher.Region<T>> storage;

    //? if >=1.21.11 {
    /*@Shadow
    @Final
    private int padding;

    @Unique
    private int silicium$padding() {
        return this.padding;
    }
    *///?} else {
    @Unique
    private int silicium$padding() {
        return 0;
    }
    //?}

    @Inject(method = "stitch", at = @At("RETURN"))
    private void silicium$trim(CallbackInfo ci) {
        int[] extent = AtlasTrim.extent(this.storage, this.mipLevel, this.silicium$padding());
        if (extent != null) {
            int[] size = AtlasTrim.trimmed(this.storageX, extent[0], this.storageY, extent[1], this.mipLevel);
            AtlasTrim.record(this.storageX, this.storageY, size[0], size[1]);
            this.storageX = size[0];
            this.storageY = size[1];
        }
    }
}
