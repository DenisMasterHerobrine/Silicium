package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.prune.PrunedAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpriteLoader.Preparations.class)
public abstract class PreparationsPruneMixin {
    @ModifyReturnValue(method = "getSprite", at = @At("RETURN"))
    private TextureAtlasSprite silicium$lateSprite(TextureAtlasSprite sprite, ResourceLocation id) {
        return PrunedAtlas.lateSprite((SpriteLoader.Preparations) (Object) this, sprite, id);
    }
}
