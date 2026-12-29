package dev.denismasterherobrine.silicium.animation;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Teaches the game's three animation shaders to find a frame in a sheet. A draw that names no frame gets what it got before.
public final class AnimationShaders {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final Map<String, Integer> SHADERS = Map.of("core/animate_sprite", 1, "core/animate_sprite_blit", 2,
            "core/animate_sprite_interpolate", 4);
    private static final int ALL = 7;
    private static final String MAIN = "void main() {";

    // The shaders the graphics device has compiled from the changed text.
    private static final AtomicInteger CHANGED = new AtomicInteger();
    private static volatile boolean told;

    private AnimationShaders() {
    }

    // Whether sheets can be drawn. VulkanMod turns the shaders into its own with rules made for the game's text.
    public static boolean ready() {
        if (CHANGED.get() == ALL && FeatureManager.isEnabled(Feature.ANIMATION_SHEETS)) {
            return true;
        }
        if (!told && FeatureManager.isEnabled(Feature.ANIMATION_SHEETS)) {
            told = true;
            LOGGER.info("[Silicium] The frames of animated textures stay separate textures: a mod or a resource pack changes how they are drawn");
        }
        return false;
    }

    // Called when the text of a shader goes to the compiler.
    public static String compiling(String namespace, String path, String source) {
        Integer bit = SHADERS.get(path);
        if (bit == null || source == null || !namespace.equals("minecraft")) {
            return source;
        }
        String changed = FeatureManager.isEnabled(Feature.ANIMATION_SHEETS) && !Platform.modLoaded("vulkanmod") ? change(path, source) : null;
        CHANGED.updateAndGet(bits -> changed != null ? bits | bit : bits & ~bit);
        return changed != null ? changed : source;
    }

    // Null if the text is not the game's own.
    static String change(String path, String source) {
        // From 26.3 on, everything the two shaders exchange has a number.
        String[] places = source.contains("layout(location = 1)") ? new String[]{"layout(location = 2) ", "layout(location = 3) "} : new String[]{"", ""};
        return switch (path) {
            case "core/animate_sprite" -> vertex(source, places);
            case "core/animate_sprite_blit" -> fragment(source, places, new String[]{"Sprite"},
                    new String[]{"(siliciumFrames.x + siliciumFrames.y * " + (AnimationSheet.FRAME_MASK + 1) + ")"});
            default -> fragment(source, places, new String[]{"CurrentSprite", "NextSprite"}, new String[]{"siliciumFrames.x", "siliciumFrames.y"});
        };
    }

    private static String vertex(String source, String[] places) {
        String id = source.contains("gl_VertexIndex") ? "gl_VertexIndex" : "gl_VertexID";
        String progress = "(" + id + " >> 3) / 1000.0";
        if (!once(source, MAIN) || !once(source, progress) || !once(source, "vec2 padding = vec2(UPadding, VPadding);")
                || !source.contains("texCoord0 = uv + (padding * direction);")) {
            return null;
        }
        // First of all: for Vulkan, 26.2 numbers what the shaders exchange in the order of use, and goes wrong if a fragment shader leaves out one
        // before the last. The size of a frame at this level: the area drawn is the frame and its border, both rounded down together.
        return source.replace(progress, "((" + id + " >> 3) & 1023) / 1000.0")
                .replace(MAIN, places[0] + "flat out ivec2 siliciumFrames;\n" + places[1] + "flat out ivec2 siliciumSize;\n\n" + MAIN + "\n"
                        + "    siliciumFrames = ivec2((" + id + " >> " + AnimationSheet.FRAME_SHIFT + ") & " + AnimationSheet.FRAME_MASK + ", ("
                        + id + " >> " + (AnimationSheet.FRAME_SHIFT + AnimationSheet.FRAME_BITS) + ") & " + AnimationSheet.FRAME_MASK + ");\n"
                        + "    siliciumSize = ivec2(ceil(vec2(SpriteMatrix[0][0], SpriteMatrix[1][1]) / (1.0 + 2.0 * vec2(UPadding, VPadding)) - 0.001));");
    }

    // numbers: which frame each texture is read for, 0 for a texture that is one frame.
    private static String fragment(String source, String[] places, String[] samplers, String[] numbers) {
        if (!once(source, MAIN)) {
            return null;
        }
        String changed = source.replace(MAIN, places[0] + "flat in ivec2 siliciumFrames;\n" + places[1] + "flat in ivec2 siliciumSize;\n\n"
                + "ivec2 siliciumTexel(int number, int height) {\n"
                + "    int rows = height / siliciumSize.y;\n"
                + "    ivec2 frame = ivec2((number - 1) / rows, (number - 1) % rows);\n"
                + "    return frame * siliciumSize + clamp(ivec2(floor(texCoord0 * vec2(siliciumSize))), ivec2(0), siliciumSize - 1);\n"
                + "}\n\n" + MAIN);
        for (int i = 0; i < samplers.length; i++) {
            String read = "textureLod(" + samplers[i] + ", texCoord0, MipMapLevel)";
            if (!once(source, read)) {
                return null;
            }
            changed = changed.replace(read, "(" + numbers[i] + " == 0 ? " + read + " : texelFetch(" + samplers[i] + ", siliciumTexel("
                    + numbers[i] + ", textureSize(" + samplers[i] + ", MipMapLevel).y), MipMapLevel))");
        }
        return changed;
    }

    private static boolean once(String text, String part) {
        int first = text.indexOf(part);
        return first >= 0 && text.indexOf(part, first + 1) < 0;
    }
}
