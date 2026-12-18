package dev.denismasterherobrine.silicium.prune;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class Requester {
    private static final String[] GAME = {"java.", "jdk.", "sun.", "net.minecraft.", "net.neoforged.", "com.mojang.", "it.unimi.", "com.google.",
            "com.llamalad7.", "org.spongepowered.", "cpw.mods.", "dev.denismasterherobrine.silicium."};
    private static final Set<String> LOOKUPS = Set.of("net.minecraft.client.resources.model.ModelBakery$ModelBakerImpl",
            "net.minecraft.client.resources.model.ModelManager", "net.minecraft.client.resources.model.AtlasSet",
            "net.minecraft.client.resources.model.AtlasSet$StitchResult", "net.minecraft.client.renderer.texture.TextureAtlas",
            "net.minecraft.client.resources.model.Material");
    private static final Pattern MIXIN_METHOD = Pattern.compile("[a-zA-Z]+\\$[a-z]{3}[0-9a-f]{3}\\$([a-z0-9_]+)\\$.*");

    private Requester() {
    }

    static String describe() {
        String mod = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(Requester::innermostMod);
        String code = mod != null ? mod : "the game";
        return BakeContext.current() == null ? code : code + ", baking models";
    }

    private static String innermostMod(Stream<StackWalker.StackFrame> frames) {
        return frames.map(Requester::mod).filter(name -> name != null).findFirst().orElse(null);
    }

    private static String mod(StackWalker.StackFrame frame) {
        String type = frame.getClassName();
        if (LOOKUPS.contains(type)) {
            return null;
        }
        for (String prefix : GAME) {
            if (type.startsWith(prefix)) {
                Matcher matcher = MIXIN_METHOD.matcher(frame.getMethodName());
                return matcher.matches() && !matcher.group(1).equals("silicium") ? matcher.group(1) : null;
            }
        }
        String module = frame.getDeclaringClass().getModule().getName();
        return (module != null ? module + " (" : "(") + type + ")";
    }
}
