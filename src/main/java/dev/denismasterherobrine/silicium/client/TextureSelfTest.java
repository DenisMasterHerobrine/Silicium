package dev.denismasterherobrine.silicium.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.denismasterherobrine.silicium.texture.SiliciumImage;
import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.ResourceLocation;

final class TextureSelfTest {
    private TextureSelfTest() {
    }

    static List<String> run() {
        RenderSystem.assertOnRenderThread();
        List<String> lines = new ArrayList<>();
        long evictedChecked = 0;
        long evictedBad = 0;
        long controlChecked = 0;
        long controlBad = 0;
        for (SpriteCompression.AtlasStats stats : SpriteCompression.atlases().values()) {
            ResourceLocation id = stats.atlas();
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id, null);
            if (!(texture instanceof TextureAtlas atlas) || stats.width() <= 0 || stats.height() <= 0) {
                continue;
            }
            try (NativeImage gpu = new NativeImage(stats.width(), stats.height(), false)) {
                RenderSystem.bindTexture(atlas.getId());
                gpu.downloadTexture(0, false);
                for (TextureAtlasSprite sprite : atlas.getTextures().values()) {
                    SpriteContents contents = sprite.contents();
                    if (contents.metadata().getSection(AnimationMetadataSection.SERIALIZER).isPresent()) {
                        continue;
                    }
                    NativeImage image = contents.getOriginalImage();
                    boolean evicted = ((SiliciumImage) (Object) image).silicium$evicted() != null;
                    boolean bad = false;
                    for (int y = 0; y < contents.height() && !bad; y++) {
                        for (int x = 0; x < contents.width(); x++) {
                            if (image.getPixelRGBA(x, y) != gpu.getPixelRGBA(sprite.getX() + x, sprite.getY() + y)) {
                                bad = true;
                                break;
                            }
                        }
                    }
                    if (evicted) {
                        evictedChecked++;
                        if (bad) {
                            evictedBad++;
                            if (evictedBad <= 5) {
                                lines.add("MISMATCH (evicted) " + contents.name() + " in " + id);
                            }
                        }
                    } else {
                        controlChecked++;
                        if (bad) {
                            controlBad++;
                        }
                    }
                }
            }
        }
        lines.add(0, String.format(Locale.ROOT, "Restored sprites: %d checked, %d mismatched. Never-evicted sprites: %d checked, %d mismatched.",
                evictedChecked, evictedBad, controlChecked, controlBad));
        return lines;
    }
}
