package dev.denismasterherobrine.silicium.analysis;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

final class PixelReadProvenance {
    static final String OWN_IMAGE = "own-image";
    static final String ALLOCATION_CHECK = "allocation-check";
    static final String UNKNOWN = "unknown";

    private static final String NATIVE_IMAGE = CompatProbes.NATIVE_IMAGE;
    private static final String NATIVE_IMAGE_DESC = "L" + NATIVE_IMAGE + ";";

    private PixelReadProvenance() {
    }

    static String classify(byte[] bytes) {
        ClassNode node = new ClassNode();
        try {
            new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
        } catch (RuntimeException e) {
            return UNKNOWN;
        }
        String worst = null;
        for (MethodNode method : node.methods) {
            if (!readsPixels(method)) {
                continue;
            }
            Frame<SourceValue>[] frames;
            try {
                frames = new Analyzer<>(new ProvenanceInterpreter()).analyze(node.name, method);
            } catch (AnalyzerException | RuntimeException e) {
                return UNKNOWN;
            }
            AbstractInsnNode[] insns = method.instructions.toArray();
            for (int i = 0; i < insns.length; i++) {
                if (!isPixelsRead(insns[i]) || frames[i] == null) {
                    continue; // not a read, or unreachable code
                }
                String kind;
                if (isComparedToZero(insns[i])) {
                    kind = ALLOCATION_CHECK;
                } else if (createdLocally(frames[i].getStack(frames[i].getStackSize() - 1))) {
                    kind = OWN_IMAGE;
                } else {
                    return UNKNOWN;
                }
                worst = worst == null || kind.equals(ALLOCATION_CHECK) ? kind : worst;
            }
        }
        return worst != null ? worst : UNKNOWN;
    }

    private static boolean readsPixels(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            if (isPixelsRead(insn)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPixelsRead(AbstractInsnNode insn) {
        return insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                && field.owner.equals(NATIVE_IMAGE) && field.name.equals("pixels");
    }

    private static boolean isComparedToZero(AbstractInsnNode read) {
        AbstractInsnNode next = real(read.getNext());
        AbstractInsnNode after = next != null ? real(next.getNext()) : null;
        return next != null && after != null && next.getOpcode() == Opcodes.LCONST_0 && after.getOpcode() == Opcodes.LCMP;
    }

    private static AbstractInsnNode real(AbstractInsnNode insn) {
        while (insn != null && insn.getOpcode() < 0) {
            insn = insn.getNext();
        }
        return insn;
    }

    private static boolean createdLocally(SourceValue value) {
        if (value == null || value.insns.isEmpty()) {
            return false;
        }
        for (AbstractInsnNode source : value.insns) {
            boolean created = source.getOpcode() == Opcodes.NEW && ((TypeInsnNode) source).desc.equals(NATIVE_IMAGE)
                    || source.getOpcode() == Opcodes.INVOKESTATIC && source instanceof MethodInsnNode call
                    && call.owner.equals(NATIVE_IMAGE) && Type.getReturnType(call.desc).getDescriptor().equals(NATIVE_IMAGE_DESC);
            if (!created) {
                return false;
            }
        }
        return true;
    }

    private static final class ProvenanceInterpreter extends SourceInterpreter {
        ProvenanceInterpreter() {
            super(Opcodes.ASM9);
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode insn, SourceValue value) {
            return new SourceValue(value.getSize(), value.insns);
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode insn, SourceValue value) {
            if (insn.getOpcode() == Opcodes.CHECKCAST) {
                return new SourceValue(value.getSize(), value.insns);
            }
            return super.unaryOperation(insn, value);
        }
    }
}
