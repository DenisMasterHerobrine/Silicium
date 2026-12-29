package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.platform.Names;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class PruneHooks {
    private record Hook(Set<String> methods, String handler) {
    }

    private static final Set<String> UPLOAD = Names.methods("net/minecraft/client/renderer/texture/TextureAtlas", "upload");
    private static final Map<String, List<Hook>> REQUIRED = Map.of(
            "TextureAtlasPruneMixin", List.of(new Hook(UPLOAD, "silicium$pruneUploadHead"), new Hook(UPLOAD, "silicium$pruneUploadReturn")),
            "SpriteLoaderPruneMixin", List.of(
                    new Hook(Names.methods("net/minecraft/client/renderer/texture/SpriteLoader", "loadAndStitch"), "silicium$pruneExpect"),
                    new Hook(Names.methods("net/minecraft/client/renderer/texture/SpriteLoader", "stitch"), "silicium$pruneStitched")));
    private static final Set<String> VERIFIED = ConcurrentHashMap.newKeySet();
    private static volatile String failure;

    private PruneHooks() {
    }

    public static void applied(ClassNode target, String mixinClassName) {
        String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        List<Hook> required = REQUIRED.get(simpleName);
        if (required == null) {
            return;
        }
        for (Hook hook : required) {
            if (!calls(target, hook)) {
                failure = "the hook " + hook.handler() + " is missing from " + target.name.replace('/', '.') + "." + hook.methods().iterator().next()
                        + " (another mod changed that method)";
                return;
            }
        }
        VERIFIED.add(simpleName);
    }

    private static boolean calls(ClassNode target, Hook hook) {
        for (MethodNode method : target.methods) {
            if (!hook.methods().contains(method.name)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.name.contains(hook.handler())) {
                    return true;
                }
            }
        }
        return false;
    }

    // targets: the classes with those hooks. A mixin is applied when its class is loaded, which can be later than the first question.
    static String problem(Class<?>... targets) {
        if (failure != null) {
            return failure;
        }
        for (String mixin : REQUIRED.keySet()) {
            if (!VERIFIED.contains(mixin)) {
                return "Silicium's " + mixin + " was not applied";
            }
        }
        return null;
    }
}
