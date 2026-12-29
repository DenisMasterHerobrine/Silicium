package dev.denismasterherobrine.silicium.client;

//? if <1.21.5 {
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
            AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id);
            if (!(texture instanceof TextureAtlas atlas) || stats.width() <= 0 || stats.height() <= 0) {
                continue;
            }
            try (NativeImage gpu = new NativeImage(stats.width(), stats.height(), false)) {
                RenderSystem.bindTexture(atlas.getId());
                gpu.downloadTexture(0, false);
                for (TextureAtlasSprite sprite : Game.sprites(atlas)) {
                    SpriteContents contents = sprite.contents();
                    if (contents.getUniqueFrames().limit(2).count() > 1) {
                        continue;
                    }
                    NativeImage image = Game.originalImage(contents);
                    boolean evicted = ((SiliciumImage) (Object) image).silicium$evicted() != null;
                    boolean bad = false;
                    for (int y = 0; y < contents.height() && !bad; y++) {
                        for (int x = 0; x < contents.width(); x++) {
                            if (Game.pixel(image, x, y) != Game.pixel(gpu, sprite.getX() + x, sprite.getY() + y)) {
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
//?} else {
/*import com.mojang.blaze3d.platform.NativeImage;
import dev.denismasterherobrine.silicium.texture.SiliciumImage;
import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

// Compares sprites with the texture files they were read from.
final class TextureSelfTest {
    private static final int LIMIT = 4000;

    private TextureSelfTest() {
    }

    static List<String> run() {
        List<String> lines = new ArrayList<>();
        long[] checked = new long[2];
        long[] bad = new long[2];
        long animated = 0;
        for (SpriteContents contents : SpriteCompression.sampleSprites(LIMIT)) {
            ResourceLocation name = contents.name();
            NativeImage image = Game.originalImage(contents);
            int kind = ((SiliciumImage) (Object) image).silicium$evicted() != null ? 0 : 1;
            boolean found = false;
            boolean equal = false;
            // The folder depends on the atlas, and a mod can have a file of that name in both.
            for (String folder : List.of("textures/", "textures/gui/sprites/")) {
                Optional<Resource> resource = Minecraft.getInstance().getResourceManager()
                        .getResource(ResourceLocation.fromNamespaceAndPath(name.getNamespace(), folder + name.getPath() + ".png"));
                if (resource.isEmpty() || equal) {
                    continue;
                }
                try (InputStream in = resource.get().open(); NativeImage file = NativeImage.read(in)) {
                    if (file.getWidth() == image.getWidth() && file.getHeight() == image.getHeight()) {
                        found = true;
                        equal = same(image, file);
                    }
                } catch (IOException e) {
                    lines.add("could not read " + name + ": " + e);
                }
            }
            if (!found) {
                continue;
            }
            checked[kind]++;
            if (kind == 0 && contents.isAnimated()) {
                animated++;
            }
            if (!equal) {
                bad[kind]++;
                if (kind == 0 && bad[0] <= 5) {
                    lines.add("MISMATCH (evicted) " + name);
                }
            }
        }
        lines.add(0, String.format(Locale.ROOT, "Restored sprites: %d checked, %d mismatched. Never-evicted sprites: %d checked, %d mismatched. %d restored ones are animated.",
                checked[0], bad[0], checked[1], bad[1], animated));
        return lines;
    }

    // Colors of fully transparent texels do not count: the game changes them for its mipmaps.
    private static boolean same(NativeImage sprite, NativeImage file) {
        for (int y = 0; y < file.getHeight(); y++) {
            for (int x = 0; x < file.getWidth(); x++) {
                int a = Game.pixel(sprite, x, y);
                int b = Game.pixel(file, x, y);
                if (a != b && (a >>> 24 != 0 || b >>> 24 != 0)) {
                    return false;
                }
            }
        }
        return true;
    }
}
*///?}
