package dev.denismasterherobrine.silicium.atlas;

import com.mojang.blaze3d.platform.GlUtil;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.nio.ByteBuffer;
import java.util.Locale;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL44C;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TextureClear {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int MIN_PIXELS = 512 * 512;
    private static volatile Boolean supported;

    private TextureClear() {
    }

    public static void created(int texture, int lastLevel, int width, int height) {
        if ((long) width * height < MIN_PIXELS || !FeatureManager.isEnabled(Feature.TEXTURE_CLEAR) || !supported()) {
            return;
        }
        for (int level = 0; level <= lastLevel && width >> level > 0 && height >> level > 0; level++) {
            GL44C.glClearTexImage(texture, level, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        }
    }

    private static boolean supported() {
        Boolean known = supported;
        if (known == null) {
            boolean nvidia = GlUtil.getVendor().toLowerCase(Locale.ROOT).contains("nvidia");
            supported = known = nvidia && GL.getCapabilities().glClearTexImage != 0;
            if (known) {
                LOGGER.debug("[Silicium] Textures are cleared when they are created");
            }
        }
        return known;
    }
}
