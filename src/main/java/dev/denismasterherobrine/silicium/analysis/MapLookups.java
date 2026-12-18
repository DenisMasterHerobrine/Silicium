package dev.denismasterherobrine.silicium.analysis;

import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class MapLookups {
    public static final String READS_ONLY = "map-reads-only";
    public static final String LOOKUPS_ONLY = "map-lookups-only";
    private static final Set<String> MAP_TYPES = Set.of("java/util/Map", "java/util/HashMap", "java/util/AbstractMap", "java/util/LinkedHashMap",
            "java/util/concurrent/ConcurrentMap", "java/util/concurrent/ConcurrentHashMap");
    private static final Set<String> READS = Set.of("get", "getOrDefault", "containsKey");
    private static final Set<String> LOOKUPS = Set.of("get", "getOrDefault", "containsKey", "put", "putIfAbsent");

    private MapLookups() {
    }

    public static ValueUseCheck.Policy fieldReads(String owner, Set<String> fields, boolean puts) {
        return new LookupPolicy(puts) {
            @Override
            public boolean isSource(AbstractInsnNode insn) {
                return insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode read
                        && read.owner.equals(owner) && fields.contains(read.name);
            }
        };
    }

    public static ValueUseCheck.Policy callResults(String owner, String name, String desc, boolean puts) {
        return new LookupPolicy(puts) {
            @Override
            public boolean isSource(AbstractInsnNode insn) {
                return insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc);
            }
        };
    }

    static String classify(byte[] bytes, String owner, String field) {
        try {
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    if ((insn.getOpcode() == Opcodes.PUTFIELD || insn.getOpcode() == Opcodes.PUTSTATIC) && insn instanceof FieldInsnNode write
                            && write.owner.equals(owner) && write.name.equals(field)) {
                        return "";
                    }
                }
            }
            if (ValueUseCheck.check(node, node.methods, fieldReads(owner, Set.of(field), false)) == null) {
                return READS_ONLY;
            }
            return ValueUseCheck.check(node, node.methods, fieldReads(owner, Set.of(field), true)) == null ? LOOKUPS_ONLY : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    static String classifyStatic(byte[] bytes, String owner, String field, Set<String> assigning) {
        try {
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    if ((insn.getOpcode() == Opcodes.PUTFIELD || insn.getOpcode() == Opcodes.PUTSTATIC) && insn instanceof FieldInsnNode write
                            && write.owner.equals(owner) && write.name.equals(field) && !assigning.contains(method.name)) {
                        return "";
                    }
                }
            }
            ValueUseCheck.Policy reads = new LookupPolicy(false) {
                @Override
                public boolean isSource(AbstractInsnNode insn) {
                    return insn.getOpcode() == Opcodes.GETSTATIC && insn instanceof FieldInsnNode read && read.owner.equals(owner)
                            && read.name.equals(field);
                }
            };
            return ValueUseCheck.check(node, node.methods, reads) == null ? READS_ONLY : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private abstract static class LookupPolicy implements ValueUseCheck.Policy {
        private final boolean puts;

        LookupPolicy(boolean puts) {
            this.puts = puts;
        }

        @Override
        public boolean allowedReceiver(MethodInsnNode call) {
            return MAP_TYPES.contains(call.owner) && (this.puts ? LOOKUPS : READS).contains(call.name);
        }
    }
}
