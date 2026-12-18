package dev.denismasterherobrine.silicium.compat.fusion;

import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.analysis.ValueUseCheck;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

final class FusionBitSetCheck {
    private static final String BIT_SET = "java/util/BitSet";
    private static final Set<String> READ_ONLY = Set.of("get", "nextSetBit", "nextClearBit", "previousSetBit", "previousClearBit",
            "cardinality", "length", "size", "isEmpty", "intersects", "equals", "hashCode", "toString", "stream", "toByteArray",
            "toLongArray", "clone");

    private FusionBitSetCheck() {
    }

    static boolean onlyRead(Class<?> type, List<Field> fields) {
        if (!MixinIntrospector.appliedForeignMixins(type.getName().replace('.', '/')).isEmpty()) {
            return false;
        }
        ClassNode node = read(type);
        if (node == null) {
            return false;
        }
        Set<String> tracked = new HashSet<>();
        for (Field field : fields) {
            tracked.add(field.getName());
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
