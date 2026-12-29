package dev.denismasterherobrine.silicium.texture;

import dev.denismasterherobrine.silicium.platform.Names;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// Runs while classes are transformed: must not reference game classes.
public final class NativeImagePixelsRewriter {
    private static final String OWNER = Names.type("com/mojang/blaze3d/platform/NativeImage");
    private static final String FIELD = Names.field("com/mojang/blaze3d/platform/NativeImage", "pixels");
    private static final String HELPER_OWNER = "dev/denismasterherobrine/silicium/texture/ImageEviction";
    private static final String HELPER_DESC = "(L" + OWNER + ";)J";
    private static final String DUCK = "dev/denismasterherobrine/silicium/texture/SiliciumImage";

    private static final Set<String> RAW_ACCESS_METHODS = Stream.concat(Stream.of("<init>", "<clinit>", "close", "toString"),
            Names.methods("com/mojang/blaze3d/platform/NativeImage", "untrack").stream()).collect(Collectors.toUnmodifiableSet());

    public record Result(int rewritten, List<String> problems) {
    }

    private NativeImagePixelsRewriter() {
    }

    public static Result rewrite(ClassNode node) {
        List<String> problems = new ArrayList<>();
        if (!node.interfaces.contains(DUCK)) {
            problems.add("Silicium's NativeImage mixin was not applied");
            return new Result(0, problems);
        }

        int rewritten = 0;
        for (MethodNode method : node.methods) {
            if (RAW_ACCESS_METHODS.contains(method.name) || method.name.contains("silicium$")) {
                continue;
            }
            List<AbstractInsnNode> reads = new ArrayList<>();
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(OWNER) && field.name.equals(FIELD)) {
                    reads.add(insn);
                }
            }
            for (AbstractInsnNode read : reads) {
                method.instructions.set(read, new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER_OWNER, "pixels", HELPER_DESC, false));
            }
            rewritten += reads.size();
        }

        MethodNode close = find(node, "close", "()V");
        if (close == null) {
            problems.add("NativeImage.close() is missing");
        } else if (!callsMethodContaining(close, "silicium$onClose")) {
            problems.add("Silicium's close() hook is missing (another mod may have replaced NativeImage.close)");
        }
        if (rewritten == 0) {
            problems.add("no pixel reads found");
        }
        return new Result(rewritten, problems);
    }

    public static int rewriteForeign(ClassNode node) {
        int rewritten = 0;
        for (MethodNode method : node.methods) {
            List<AbstractInsnNode> reads = null;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(OWNER) && field.name.equals(FIELD)) {
                    if (reads == null) {
                        reads = new ArrayList<>();
                    }
                    reads.add(insn);
                }
            }
            if (reads != null) {
                for (AbstractInsnNode read : reads) {
                    method.instructions.set(read, new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER_OWNER, "pixels", HELPER_DESC, false));
                }
                rewritten += reads.size();
            }
        }
        return rewritten;
    }

    private static MethodNode find(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean callsMethodContaining(MethodNode method, String fragment) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.name.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
