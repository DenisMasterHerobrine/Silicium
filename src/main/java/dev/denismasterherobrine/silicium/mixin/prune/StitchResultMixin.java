package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.PrunedAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.AtlasSet;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AtlasSet.StitchResult.class)
public abstract class StitchResultMixin {
    @Shadow
    @Final
    private SpriteLoader.Preparations preparations;

    @ModifyReturnValue(method = "getSprite", at = @At("RETURN"))
    private TextureAtlasSprite silicium$lateSprite(TextureAtlasSprite sprite, ResourceLocation id) {
        if (sprite != null) {
            AssetPruning.requested(id);
            return sprite;
        }
        if (id == AssetPruning.PROBE) {
            AssetPruning.probed(1);
            return null;
        }
        PrunedAtlas state = PrunedAtlas.forPreparations(this.preparations);
        return state != null ? state.lateSprite(id) : null;
    }
}
