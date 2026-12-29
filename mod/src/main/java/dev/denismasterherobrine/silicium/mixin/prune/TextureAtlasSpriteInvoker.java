package dev.denismasterherobrine.silicium.mixin.prune;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TextureAtlasSprite.class)
public interface TextureAtlasSpriteInvoker {
    //? if >=1.21.11 {
    /*@Invoker("<init>")
    static TextureAtlasSprite silicium$create(ResourceLocation atlasLocation, SpriteContents contents, int atlasWidth, int atlasHeight, int x, int y,
                                              int padding) {
        throw new AssertionError();
    }

    @Accessor("padding")
    int silicium$prunePadding();
    *///?} else {
    @Invoker("<init>")
    static TextureAtlasSprite silicium$create(ResourceLocation atlasLocation, SpriteContents contents, int atlasWidth, int atlasHeight, int x, int y) {
        throw new AssertionError();
    }
    //?}
}
