package dev.denismasterherobrine.silicium.coremod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class LambdaRewrite {
    static final String METAFACTORY_OWNER = "java/lang/invoke/LambdaMetafactory";
    private static final String CONSUMER = "java/util/function/Consumer";
    static final Handle BOOTSTRAP = new Handle(Opcodes.H_INVOKESTATIC, "dev/denismasterherobrine/silicium/lambda/LazyLambdas", "metafactory",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;"
                    + "Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false);

    private LambdaRewrite() {
    }

    static boolean eligible(String name, String descriptor, Handle bootstrap, Object[] arguments) {
        if (!bootstrap.getOwner().equals(METAFACTORY_OWNER) || !bootstrap.getName().equals("metafactory") || !descriptor.startsWith("()L")
                || arguments.length != 3 || !(arguments[0] instanceof Type) || !(arguments[1] instanceof Handle)
                || !(arguments[2] instanceof Type)) {
            return false;
        }
        return !Type.getReturnType(descriptor).getInternalName().equals(CONSUMER);
    }

    static int rewrite(ClassNode node) {
        Set<MethodNode> stripped = strippedByDistCleaner(node, currentDist());
        int count = 0;
        for (MethodNode method : node.methods) {
            if (stripped.contains(method)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof InvokeDynamicInsnNode indy && eligible(indy.name, indy.desc, indy.bsm, indy.bsmArgs)) {
                    indy.bsm = BOOTSTRAP;
                    count++;
                }
            }
        }
        return count;
    }

    private static final String ONLY_IN = "Lnet/neoforged/api/distmarker/OnlyIn;";
    private static final String ONLY_INS = "Lnet/neoforged/api/distmarker/OnlyIns;";

    // Same rules as FML's RuntimeDistCleaner (FML 4.0).
    static Set<MethodNode> strippedByDistCleaner(ClassNode node, String dist) {
        if (dist == null) {
            return Set.of();
        }
        Set<MethodNode> removed = new HashSet<>();
        List<Handle> lambdas = new ArrayList<>();
        for (MethodNode method : node.methods) {
            if (otherSide(method.visibleAnnotations, dist)) {
                removed.add(method);
                lambdaTargets(method, lambdas);
            }
        }
        while (!lambdas.isEmpty()) {
            List<Handle> next = new ArrayList<>();
            for (MethodNode method : node.methods) {
                if ((method.access & Opcodes.ACC_SYNTHETIC) == 0 || removed.contains(method)) {
                    continue;
                }
                for (Handle handle : lambdas) {
                    if (method.name.equals(handle.getName()) && method.desc.equals(handle.getDesc())) {
                        removed.add(method);
                        lambdaTargets(method, next);
                        break;
                    }
                }
            }
            lambdas = next;
        }
        return removed;
    }

    private static void lambdaTargets(MethodNode method, List<Handle> out) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof InvokeDynamicInsnNode indy && indy.bsm.getOwner().equals(METAFACTORY_OWNER)
                    && indy.bsm.getName().equals("metafactory") && indy.bsmArgs.length > 1 && indy.bsmArgs[1] instanceof Handle handle) {
                out.add(handle);
            }
        }
    }

    private static boolean otherSide(List<AnnotationNode> annotations, String dist) {
        if (annotations == null) {
            return false;
        }
        for (AnnotationNode annotation : annotations) {
            if (ONLY_IN.equals(annotation.desc)) {
                if (otherSide(annotation, dist)) {
                    return true;
                }
            } else if (ONLY_INS.equals(annotation.desc) && annotation.values != null) {
                int index = annotation.values.indexOf("value");
                if (index >= 0 && index + 1 < annotation.values.size() && annotation.values.get(index + 1) instanceof List<?> nested) {
                    for (Object inner : nested) {
                        if (inner instanceof AnnotationNode innerAnnotation && ONLY_IN.equals(innerAnnotation.desc) && otherSide(innerAnnotation, dist)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean otherSide(AnnotationNode onlyIn, String dist) {
        List<Object> values = onlyIn.values;
        if (values == null || values.contains("_interface")) {
            return false;
        }
        int index = values.indexOf("value");
        return index >= 0 && index + 1 < values.size() && values.get(index + 1) instanceof String[] value && value.length > 1
                && !value[1].equals(dist);
    }

    private static String currentDist() {
        String dist = DIST;
        if (dist == null) {
            try {
                dist = ((Enum<?>) net.neoforged.fml.loading.FMLLoader.class.getMethod("getDist").invoke(null)).name();
            } catch (Throwable t) {
                return "";
            }
            DIST = dist;
        }
        return dist;
    }

    private static volatile String DIST;
}
