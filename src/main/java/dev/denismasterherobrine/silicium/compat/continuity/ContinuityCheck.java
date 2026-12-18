package dev.denismasterherobrine.silicium.compat.continuity;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// Runs while classes are transformed: must not reference game classes.
public final class ContinuityCheck {
    private static volatile boolean redirected;

    private ContinuityCheck() {
    }

    public static boolean redirected() {
        return redirected;
    }

    public static void applied(ClassNode target) {
        boolean wraps = false;
        boolean lookups = false;
        for (MethodNode method : target.methods) {
            if (method.name.contains("silicium$find")) {
                wraps = true;
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode call && call.owner.equals("com/google/common/collect/ImmutableMap")
                        && (call.name.equals("get") || call.name.equals("getOrDefault") || call.name.equals("containsKey") || call.name.equals("entrySet"))) {
                    lookups = true;
                }
            }
        }
        redirected = wraps && !lookups;
    }
}
