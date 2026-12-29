package dev.denismasterherobrine.silicium.mixin.texture;

import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
public abstract class TextureAtlasMixin {
    //? if >=1.21.11 {
    /*@Shadow
    private List<net.minecraft.client.renderer.texture.TextureAtlasSprite> sprites;
    *///?} else {
    @Shadow
    private List<SpriteContents> sprites;
    //?}

    @Shadow
    @Final
    private ResourceLocation location;

    @Inject(method = "upload", at = @At("RETURN"))
    private void silicium$afterUpload(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        SpriteCompression.onAtlasUploaded(this.location, preparations.width(), preparations.height(), this.sprites);
    }
}
