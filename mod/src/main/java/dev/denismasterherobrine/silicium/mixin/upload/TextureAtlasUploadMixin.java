package dev.denismasterherobrine.silicium.mixin.upload;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

// The game makes a temporary texture for every sprite and deletes them only at the end; the driver never gives that memory back.
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasUploadMixin {
    @Unique
    private static final int SILICIUM$PORTION = 1024;

    @Shadow
    private List<TextureAtlasSprite> sprites;

    @Shadow
    private List<SpriteContents.AnimationState> animatedTexturesStates;

    @WrapMethod(method = "uploadInitialContents")
    private void silicium$inPortions(Operation<Void> original) {
        List<TextureAtlasSprite> all = this.sprites;
        List<SpriteContents.AnimationState> animations = this.animatedTexturesStates;
        if (all.size() <= SILICIUM$PORTION || !FeatureManager.isEnabled(Feature.ATLAS_UPLOAD)) {
            original.call();
            return;
        }
        List<TextureAtlasSprite> still = new ArrayList<>(all.size());
        for (TextureAtlasSprite sprite : all) {
            if (!sprite.contents().isAnimated()) {
                still.add(sprite);
            }
        }
        if (still.size() <= SILICIUM$PORTION) {
            original.call();
            return;
        }
        try {
            for (int from = 0; from < still.size(); from += SILICIUM$PORTION) {
                int to = Math.min(from + SILICIUM$PORTION, still.size());
                this.sprites = still.subList(from, to);
                // The method ends by drawing the animations: once is enough.
                this.animatedTexturesStates = to < still.size() ? List.of() : animations;
                original.call();
            }
        } finally {
            this.sprites = all;
            this.animatedTexturesStates = animations;
        }
    }
}
