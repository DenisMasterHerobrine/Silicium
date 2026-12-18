package dev.denismasterherobrine.silicium.quad;

import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class QuadStateCheckExtension implements IExtension {
    private static final String BAKED_QUAD = "net/minecraft/client/renderer/block/model/BakedQuad";
    private static final Set<String> VANILLA_FIELDS = Set.of("vertices", "tintIndex", "direction", "sprite", "shade", "hasAmbientOcclusion");

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
    }

    @Override
    public void postApply(ITargetClassContext context) {
        ClassNode node = context.getClassNode();
        if (!node.name.equals(BAKED_QUAD)) {
            return;
        }
        try {
            String problem = findExternallyWrittenField(node);
            if (problem != null) {
                FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, problem);
            }
        } catch (RuntimeException e) {
            FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, "could not verify BakedQuad: " + e);
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    static String findExternallyWrittenField(ClassNode node) {
        Set<String> added = new HashSet<>();
        for (FieldNode field : node.fields) {
            if ((field.access & Opcodes.ACC_STATIC) == 0 && !VANILLA_FIELDS.contains(field.name)
                    && !field.name.startsWith("silicium$")) {
                added.add(field.name);
            }
        }
        if (added.isEmpty()) {
            return null;
        }

        Map<String, MethodNode> methods = new HashMap<>();
        for (MethodNode method : node.methods) {
            methods.put(method.name + method.desc, method);
        }
        Set<String> construction = new HashSet<>();
        Deque<MethodNode> queue = new ArrayDeque<>();
        for (MethodNode method : node.methods) {
            if (method.name.equals("<init>")) {
                construction.add(method.name + method.desc);
                queue.add(method);
            }
        }
        while (!queue.isEmpty()) {
            for (AbstractInsnNode insn : queue.poll().instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(node.name)) {
                    MethodNode target = methods.get(call.name + call.desc);
                    if (target != null && (target.access & Opcodes.ACC_PRIVATE) != 0 && construction.add(call.name + call.desc)) {
                        queue.add(target);
                    }
                }
            }
        }

        for (MethodNode method : node.methods) {
            if (construction.contains(method.name + method.desc)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.PUTFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(node.name) && added.contains(field.name)
                        && !isLazyInitialization(method, field) && !isCacheReset(field)) {
                    String mixin = MixinIntrospector.mergedBy(method);
                    return "BakedQuad." + field.name + " is modified after construction by "
                            + (mixin != null ? mixin : "BakedQuad." + method.name) + ", so identical quads cannot be shared";
                }
            }
        }
        return null;
    }

    private static boolean isLazyInitialization(MethodNode method, FieldInsnNode write) {
        if (!method.desc.startsWith("()") || (method.access & Opcodes.ACC_STATIC) != 0) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null && insn != write; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode read
                    && read.owner.equals(write.owner) && read.name.equals(write.name)) {
                AbstractInsnNode next = real(insn.getNext());
                if (next != null && isConstant(next.getOpcode())) {
                    next = real(next.getNext());
                }
                if (next != null && next.getOpcode() >= Opcodes.LCMP && next.getOpcode() <= Opcodes.DCMPG) {
                    next = real(next.getNext());
                }
                if (next != null && isConditionalJump(next.getOpcode())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isCacheReset(FieldInsnNode write) {
        AbstractInsnNode value = write.getPrevious();
        while (value != null && value.getOpcode() < 0) {
            value = value.getPrevious();
        }
        return value != null && value.getOpcode() == Opcodes.ACONST_NULL;
    }

    private static AbstractInsnNode real(AbstractInsnNode insn) {
        while (insn != null && insn.getOpcode() < 0) {
            insn = insn.getNext();
        }
        return insn;
    }

    private static boolean isConstant(int op) {
        return op >= Opcodes.ACONST_NULL && op <= Opcodes.LDC;
    }

    private static boolean isConditionalJump(int op) {
        return op >= Opcodes.IFEQ && op <= Opcodes.IF_ACMPNE || op == Opcodes.IFNULL || op == Opcodes.IFNONNULL;
    }
}
