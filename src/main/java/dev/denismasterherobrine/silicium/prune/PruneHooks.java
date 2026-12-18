package dev.denismasterherobrine.silicium.prune;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class PruneHooks {
    private static final Map<String, String[][]> REQUIRED = Map.of(
            "TextureAtlasPruneMixin", new String[][]{{"upload", "silicium$pruneUploadHead"}, {"upload", "silicium$pruneUploadReturn"}},
            "SpriteLoaderPruneMixin", new String[][]{{"loadAndStitch", "silicium$pruneExpect"}, {"stitch", "silicium$pruneStitched"}});
    private static final Set<String> VERIFIED = ConcurrentHashMap.newKeySet();
    private static volatile String failure;

    private PruneHooks() {
    }

    public static void applied(ClassNode target, String mixinClassName) {
        String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        String[][] required = REQUIRED.get(simpleName);
        if (required == null) {
            return;
        }
        for (String[] hook : required) {
            if (!calls(target, hook[0], hook[1])) {
                failure = "the hook " + hook[1] + " is missing from " + target.name.replace('/', '.') + "." + hook[0]
                        + " (another mod changed that method)";
                return;
            }
        }
        VERIFIED.add(simpleName);
    }

    private static boolean calls(ClassNode target, String methodName, String handler) {
        for (MethodNode method : target.methods) {
            if (!method.name.equals(methodName)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.name.contains(handler)) {
                    return true;
                }
            }
        }
        return false;
    }

    static String problem() {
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
