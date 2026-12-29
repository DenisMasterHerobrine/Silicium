package dev.denismasterherobrine.silicium.compat.fusion;

import dev.denismasterherobrine.silicium.analysis.MergedClasses;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.analysis.ValueUseCheck;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class FusionBitSetCheck {
    private static final String BIT_SET = "java/util/BitSet";
    private static final Set<String> READ_ONLY = Set.of("get", "nextSetBit", "nextClearBit", "previousSetBit", "previousClearBit",
            "cardinality", "length", "size", "isEmpty", "intersects", "equals", "hashCode", "toString", "stream", "toByteArray",
            "toLongArray", "clone");

    private FusionBitSetCheck() {
    }

    static boolean onlyRead(Class<?> type, List<Field> fields) {
        if (!MergedClasses.installed()) {
            return false;
        }
        Set<String> tracked = new HashSet<>();
        for (Field field : fields) {
            tracked.add(field.getName());
        }
        MergedClasses.Merged merged = MergedClasses.take(type.getName().replace('.', '/'));
        ClassNode node = merged != null ? merged.node() : read(type);
        if (node == null || merged != null && (merged.innerClassFields() == null || !Collections.disjoint(merged.innerClassFields(), tracked)
                || handsOutBitSets(node))) {
            return false;
        }
        return ValueUseCheck.check(node, node.methods, new ValueUseCheck.Policy() {
            @Override
            public boolean isSource(AbstractInsnNode insn) {
                return insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(node.name) && tracked.contains(field.name);
            }

            @Override
            public boolean allowedReceiver(MethodInsnNode call) {
                return call.owner.equals(BIT_SET) && READ_ONLY.contains(call.name);
            }

            @Override
            public boolean allowedArgument(MethodInsnNode call, int index) {
                return call.owner.equals(BIT_SET);
            }
        }) == null;
    }

    // Injectors get values through parameters the check does not follow.
    private static boolean handsOutBitSets(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (MixinIntrospector.mergedBy(method) != null && method.desc.contains("L" + BIT_SET + ";")) {
                return true;
            }
        }
        return false;
    }

    private static ClassNode read(Class<?> type) {
        String resource = type.getName().replace('.', '/') + ".class";
        ClassLoader loader = type.getClassLoader();
        try (InputStream in = loader != null ? loader.getResourceAsStream(resource) : ClassLoader.getSystemResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, 0);
            return node;
        } catch (Exception e) {
            return null;
        }
    }
}
