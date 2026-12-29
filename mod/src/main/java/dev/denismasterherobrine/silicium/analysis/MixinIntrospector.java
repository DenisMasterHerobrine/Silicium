package dev.denismasterherobrine.silicium.analysis;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.service.MixinService;

public final class MixinIntrospector {
    private static final String MIXIN_MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final String OWN_PREFIX = "dev.denismasterherobrine.silicium.";

    private MixinIntrospector() {
    }

    public static String mergedBy(MethodNode method) {
        if (method.visibleAnnotations == null) {
            return null;
        }
        for (AnnotationNode annotation : method.visibleAnnotations) {
            if (MIXIN_MERGED.equals(annotation.desc) && annotation.values != null) {
                for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                    if ("mixin".equals(annotation.values.get(i))) {
                        return String.valueOf(annotation.values.get(i + 1));
                    }
                }
            }
        }
        return null;
    }

    public static boolean isOwn(String mixinClass) {
        return mixinClass != null && mixinClass.replace('/', '.').startsWith(OWN_PREFIX);
    }

    public static Map<String, Set<String>> foreignFieldAccess(ClassNode target, String owner, Set<String> fields) {
        Map<String, Set<String>> out = new HashMap<>();
        for (MethodNode method : target.methods) {
            String mixin = mergedBy(method);
            if (mixin == null || isOwn(mixin)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FieldInsnNode field && field.owner.equals(owner) && fields.contains(field.name)) {
                    out.computeIfAbsent(field.name, k -> new TreeSet<>()).add(mixin);
                }
            }
        }
        return out;
    }

    // Fields of the class being transformed that inner classes of its mixins use directly. Null if one of them cannot be read.
    public static Set<String> innerClassFields(ITargetClassContext context) throws ReflectiveOperationException {
        String target = context.getClassNode().name;
        Set<String> owners = new HashSet<>();
        owners.add(target);
        Set<String> inner = new HashSet<>();
        for (Object mixin : appliedMixins(context)) {
            owners.add(((IMixinInfo) mixin).getClassName().replace('.', '/'));
            collectInnerClasses(mixin, inner);
        }
        Set<String> names = new HashSet<>();
        for (String innerClass : inner) {
            try {
                // Not getClassNode(name, false): ModLauncher always throws for it.
                ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(innerClass.replace('/', '.'));
                for (MethodNode method : node.methods) {
                    for (AbstractInsnNode insn : method.instructions) {
                        if (insn instanceof FieldInsnNode field && owners.contains(field.owner)) {
                            names.add(field.name);
                        }
                    }
                }
            } catch (Exception e) {
                return null;
            }
        }
        return names;
    }

    // Not ClassInfo.getAppliedMixins(): it is always empty for a target class.
    private static Collection<?> appliedMixins(ITargetClassContext context) throws ReflectiveOperationException {
        Field field = context.getClass().getDeclaredField("mixins");
        field.setAccessible(true);
        if (field.get(context) instanceof Collection<?> mixins && !mixins.isEmpty()) {
            return mixins;
        }
        throw new NoSuchFieldException("no mixins recorded for " + context.getClassNode().name);
    }

    private static void collectInnerClasses(Object mixin, Set<String> out) throws ReflectiveOperationException {
        addNames(mixin.getClass().getDeclaredMethod("getInnerClasses"), mixin, out);
        Method synthetic;
        try {
            synthetic = mixin.getClass().getDeclaredMethod("getSyntheticInnerClasses");
        } catch (NoSuchMethodException e) {
            // Since Mixin 0.17.1 getInnerClasses has them too
            return;
        }
        addNames(synthetic, mixin, out);
    }

    private static void addNames(Method getter, Object mixin, Set<String> out) throws ReflectiveOperationException {
        getter.setAccessible(true);
        for (Object name : (Collection<?>) getter.invoke(mixin)) {
            out.add(String.valueOf(name));
        }
    }

    // Whether a method of the class can only run as part of `callers` (name + descriptor), directly or through others like it.
    public static boolean onlyCalledFrom(ClassNode owner, MethodNode method, Set<String> callers) {
        Set<String> seen = new HashSet<>();
        Deque<MethodNode> pending = new ArrayDeque<>(List.of(method));
        while (!pending.isEmpty()) {
            MethodNode current = pending.poll();
            if (!seen.add(current.name + current.desc)) {
                continue;
            }
            if ((current.access & Opcodes.ACC_PRIVATE) == 0 && !isInjector(current)) {
                return false;
            }
            boolean called = false;
            for (MethodNode caller : owner.methods) {
                if (caller == current || !calls(owner, caller, current)) {
                    continue;
                }
                called = true;
                if (!callers.contains(caller.name + caller.desc)) {
                    pending.add(caller);
                }
            }
            if (!called) {
                return false;
            }
        }
        return true;
    }

    private static boolean calls(ClassNode owner, MethodNode caller, MethodNode method) {
        for (AbstractInsnNode insn : caller.instructions) {
            if (insn instanceof MethodInsnNode call) {
                if (call.owner.equals(owner.name) && call.name.equals(method.name) && call.desc.equals(method.desc)) {
                    return true;
                }
            } else if (insn instanceof InvokeDynamicInsnNode indy) {
                for (Object argument : indy.bsmArgs) {
                    if (argument instanceof Handle handle && handle.getOwner().equals(owner.name) && handle.getName().equals(method.name)
                            && handle.getDesc().equals(method.desc)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // Mixin gives injector methods a unique name: nothing outside of the class calls them.
    private static boolean isInjector(MethodNode method) {
        for (AnnotationNode annotation : annotations(method)) {
            if (annotation.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") || annotation.desc.startsWith("Lcom/llamalad7/mixinextras/")) {
                return true;
            }
        }
        return false;
    }

    // Whether an injector's annotation names one of the methods as its target, with or without a descriptor.
    public static boolean injectsInto(MethodNode method, Set<String> targets) {
        for (AnnotationNode annotation : annotations(method)) {
            if (annotation.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if (!"method".equals(annotation.values.get(i)) || !(annotation.values.get(i + 1) instanceof List<?> selectors)) {
                    continue;
                }
                for (Object selector : selectors) {
                    String text = String.valueOf(selector);
                    int end = text.indexOf('(');
                    String name = text.substring(text.lastIndexOf(';', end < 0 ? text.length() : end) + 1, end < 0 ? text.length() : end);
                    if (targets.contains(name) || name.indexOf('*') >= 0 || name.startsWith("/") || name.startsWith("@")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        List<AnnotationNode> all = new ArrayList<>();
        if (method.visibleAnnotations != null) {
            all.addAll(method.visibleAnnotations);
        }
        if (method.invisibleAnnotations != null) {
            all.addAll(method.invisibleAnnotations);
        }
        return all;
    }

    // The instruction before, without labels, line numbers and frames.
    public static AbstractInsnNode previous(AbstractInsnNode insn) {
        AbstractInsnNode previous = insn == null ? null : insn.getPrevious();
        while (previous != null && previous.getOpcode() < 0) {
            previous = previous.getPrevious();
        }
        return previous;
    }
}
