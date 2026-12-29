package dev.denismasterherobrine.silicium.mixin.prune;

import net.minecraft.client.renderer.texture.Stitcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Stitcher.class)
public interface StitcherAccess {
    @Accessor("mipLevel")
    int silicium$pruneMipLevel();

    @Accessor("padding")
    int silicium$prunePadding();
}
