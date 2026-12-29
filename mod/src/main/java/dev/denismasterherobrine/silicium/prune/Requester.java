package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.platform.Names;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class Requester {
    private static final String[] GAME = {"java.", "jdk.", "sun.", "net.minecraft.", "net.neoforged.", "com.mojang.", "it.unimi.", "com.google.",
            "com.llamalad7.", "org.spongepowered.", "cpw.mods.", "dev.denismasterherobrine.silicium."};
    private static final Set<String> LOOKUPS = Set.of(Names.type("net/minecraft/client/resources/model/ModelBakery$ModelBakerImpl"),
            Names.type("net/minecraft/client/resources/model/ModelManager"), Names.type("net/minecraft/client/resources/model/AtlasSet"),
            Names.type("net/minecraft/client/resources/model/AtlasSet$StitchResult"), Names.type("net/minecraft/client/renderer/texture/TextureAtlas"),
            Names.type("net/minecraft/client/resources/model/Material"), Names.type("net/minecraft/client/resources/model/AtlasManager"),
            Names.type("net/minecraft/client/renderer/texture/SpriteLoader$Preparations"),
            Names.type("net/minecraft/client/resources/model/sprite/AtlasManager"),
            Names.type("net/minecraft/client/resources/model/sprite/MaterialBaker"));
    private static final Pattern MIXIN_METHOD = Pattern.compile("[a-zA-Z]+\\$[a-z]{3}[0-9a-f]{3}\\$([a-z0-9_]+)\\$.*");

    private Requester() {
    }

    static String describe() {
        String mod = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(Requester::innermostMod);
        String code = mod != null ? mod : "the game";
        return baking() ? code + ", baking models" : code;
    }

    private static boolean baking() {
        //? if bakery {
        return BakeContext.current() != null;
        //?} else {
        /*String bakery = Names.type("net/minecraft/client/resources/model/ModelBakery").replace('/', '.');
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame -> frame.getClassName().startsWith(bakery)));
        *///?}
    }

    private static String innermostMod(Stream<StackWalker.StackFrame> frames) {
        return frames.map(Requester::mod).filter(name -> name != null).findFirst().orElse(null);
    }

    private static String mod(StackWalker.StackFrame frame) {
        String type = frame.getClassName();
        if (LOOKUPS.contains(type.replace('.', '/'))) {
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
