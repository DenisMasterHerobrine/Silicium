package dev.denismasterherobrine.silicium.analysis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;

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

    public static Map<String, Set<String>> appliedMixinFieldAccess(String targetClass, Set<String> fields) {
        Map<String, Set<String>> out = new HashMap<>();
        ClassInfo info = ClassInfo.fromCache(targetClass);
        if (info == null) {
            return out;
        }
        for (IMixinInfo mixin : info.getAppliedMixins()) {
            if (isOwn(mixin.getClassName())) {
                continue;
            }
            ClassNode node;
            try {
                node = mixin.getClassNode(0);
            } catch (RuntimeException e) {
                for (String field : fields) {
                    out.computeIfAbsent(field, k -> new TreeSet<>()).add(mixin.getClassName() + " (unreadable)");
                }
                continue;
            }
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn instanceof FieldInsnNode field && fields.contains(field.name)) {
                        out.computeIfAbsent(field.name, k -> new TreeSet<>()).add(mixin.getClassName());
                    }
                }
            }
        }
        return out;
    }

    public static List<String> appliedForeignMixins(String targetClass) {
        ClassInfo info = ClassInfo.fromCache(targetClass);
        if (info == null) {
            return List.of();
        }
        return info.getAppliedMixins().stream().map(IMixinInfo::getClassName).filter(name -> !isOwn(name)).sorted().toList();
    }
}
