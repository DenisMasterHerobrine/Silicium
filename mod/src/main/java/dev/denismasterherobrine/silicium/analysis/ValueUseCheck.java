package dev.denismasterherobrine.silicium.analysis;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.Interpreter;
import org.objectweb.asm.tree.analysis.Value;

// Runs while classes are transformed: ASM only, no game classes.
public final class ValueUseCheck {
    private ValueUseCheck() {
    }

    public interface Policy {
        boolean isSource(AbstractInsnNode insn);

        boolean allowedReceiver(MethodInsnNode call);

        default boolean allowedArgument(MethodInsnNode call, int index) {
            return false;
        }
    }

    public static String check(ClassNode owner, Iterable<MethodNode> roots, Policy policy) {
        Deque<Object[]> work = new ArrayDeque<>();
        for (MethodNode method : roots) {
            work.add(new Object[] {method, -1});
        }
        Set<String> done = new HashSet<>();
        while (!work.isEmpty()) {
            Object[] item = work.poll();
            MethodNode method = (MethodNode) item[0];
            int slot = (Integer) item[1];
            if (!done.add(method.name + method.desc + "#" + slot)) {
                continue;
            }
            String problem = checkMethod(owner, method, policy, slot, work);
            if (problem != null) {
                return owner.name + "." + method.name + ": " + problem;
            }
        }
        return null;
    }

    private static String checkMethod(ClassNode owner, MethodNode method, Policy policy, int slot, Deque<Object[]> work) {
        if (method.instructions.size() == 0) {
            return null;
        }
        Frame<Taint>[] frames;
        try {
            frames = new Analyzer<>(new TaintInterpreter(policy, slot)).analyze(owner.name, method);
        } catch (AnalyzerException e) {
            return "could not be analyzed (" + e.getMessage() + ")";
        }
        AbstractInsnNode[] insns = method.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            Frame<Taint> frame = frames[i];
            AbstractInsnNode insn = insns[i];
            if (frame == null || insn.getOpcode() < 0) {
                continue;
            }
            int consumed = consumedValues(insn);
            for (int k = 0; k < consumed; k++) {
                Taint value = frame.getStack(frame.getStackSize() - consumed + k);
                if (value.tainted && !allowed(owner, policy, insn, k, work)) {
                    return describe(insn);
                }
            }
        }
        return null;
    }

    private static String describe(AbstractInsnNode insn) {
        if (insn instanceof MethodInsnNode call) {
            return "passes it to " + call.owner + "." + call.name;
        }
        return switch (insn.getOpcode()) {
            case Opcodes.ARETURN -> "returns it";
            case Opcodes.PUTFIELD, Opcodes.PUTSTATIC -> "stores it in a field";
            case Opcodes.AASTORE -> "stores it in an array";
            case Opcodes.INVOKEDYNAMIC -> "captures it in a lambda of another class";
            default -> "uses it with opcode " + insn.getOpcode();
        };
    }

    private static int consumedValues(AbstractInsnNode insn) {
        int op = insn.getOpcode();
        return switch (op) {
            case Opcodes.INVOKEVIRTUAL, Opcodes.INVOKESPECIAL, Opcodes.INVOKEINTERFACE ->
                    Type.getArgumentTypes(((MethodInsnNode) insn).desc).length + 1;
            case Opcodes.INVOKESTATIC -> Type.getArgumentTypes(((MethodInsnNode) insn).desc).length;
            case Opcodes.INVOKEDYNAMIC -> Type.getArgumentTypes(((InvokeDynamicInsnNode) insn).desc).length;
            case Opcodes.PUTFIELD, Opcodes.IF_ACMPEQ, Opcodes.IF_ACMPNE -> 2;
            case Opcodes.AASTORE, Opcodes.IASTORE, Opcodes.LASTORE, Opcodes.FASTORE, Opcodes.DASTORE, Opcodes.BASTORE, Opcodes.CASTORE,
                 Opcodes.SASTORE -> 3;
            case Opcodes.AALOAD, Opcodes.IALOAD, Opcodes.LALOAD, Opcodes.FALOAD, Opcodes.DALOAD, Opcodes.BALOAD, Opcodes.CALOAD,
                 Opcodes.SALOAD -> 2;
            case Opcodes.PUTSTATIC, Opcodes.ARETURN, Opcodes.ATHROW, Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.MONITORENTER,
                 Opcodes.MONITOREXIT, Opcodes.INSTANCEOF, Opcodes.ARRAYLENGTH -> 1;
            default -> 0;
        };
    }

    private static boolean allowed(ClassNode owner, Policy policy, AbstractInsnNode insn, int index, Deque<Object[]> work) {
        int op = insn.getOpcode();
        switch (op) {
            case Opcodes.IF_ACMPEQ, Opcodes.IF_ACMPNE, Opcodes.IFNULL, Opcodes.IFNONNULL, Opcodes.INSTANCEOF,
                 Opcodes.MONITORENTER, Opcodes.MONITOREXIT:
                return true;
            case Opcodes.INVOKEVIRTUAL, Opcodes.INVOKESPECIAL, Opcodes.INVOKEINTERFACE, Opcodes.INVOKESTATIC: {
                MethodInsnNode call = (MethodInsnNode) insn;
                boolean receiver = op != Opcodes.INVOKESTATIC && index == 0;
                int argument = op == Opcodes.INVOKESTATIC ? index : index - 1;
                if (receiver ? policy.allowedReceiver(call) : policy.allowedArgument(call, argument)) {
                    return true;
                }
                if (call.owner.equals(owner.name) && !receiver) {
                    MethodNode target = find(owner, call.name, call.desc);
                    if (target == null) {
                        return false;
                    }
                    work.add(new Object[] {target, slotOf(target, argument)});
                    return true;
                }
                return false;
            }
            case Opcodes.INVOKEDYNAMIC: {
                InvokeDynamicInsnNode indy = (InvokeDynamicInsnNode) insn;
                if (indy.bsmArgs.length < 2 || !(indy.bsmArgs[1] instanceof Handle handle) || !handle.getOwner().equals(owner.name)) {
                    return false;
                }
                MethodNode target = find(owner, handle.getName(), handle.getDesc());
                if (target == null || handle.getTag() != Opcodes.H_INVOKESTATIC) {
                    return false;
                }
                work.add(new Object[] {target, slotOf(target, index)});
                return true;
            }
            default:
                return false;
        }
    }

    private static int slotOf(MethodNode method, int argument) {
        int slot = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
        Type[] arguments = Type.getArgumentTypes(method.desc);
        for (int i = 0; i < argument && i < arguments.length; i++) {
            slot += arguments[i].getSize();
        }
        return slot;
    }

    private static MethodNode find(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private record Taint(int size, boolean tainted) implements Value {
        static final Taint ONE = new Taint(1, false);
        static final Taint TWO = new Taint(2, false);

        @Override
        public int getSize() {
            return this.size;
        }
    }

    private static final class TaintInterpreter extends Interpreter<Taint> {
        private final Policy policy;
        private final int taintedSlot;

        TaintInterpreter(Policy policy, int taintedSlot) {
            super(Opcodes.ASM9);
            this.policy = policy;
            this.taintedSlot = taintedSlot;
        }

        @Override
        public Taint newValue(Type type) {
            if (type == null) {
                return Taint.ONE;
            }
            return type == Type.VOID_TYPE ? null : type.getSize() == 2 ? Taint.TWO : Taint.ONE;
        }

        @Override
        public Taint newParameterValue(boolean isInstanceMethod, int local, Type type) {
            Taint value = this.newValue(type);
            return local == this.taintedSlot && value != null ? new Taint(value.size, true) : value;
        }

        @Override
        public Taint newOperation(AbstractInsnNode insn) {
            Taint value = switch (insn.getOpcode()) {
                case Opcodes.LCONST_0, Opcodes.LCONST_1, Opcodes.DCONST_0, Opcodes.DCONST_1 -> Taint.TWO;
                case Opcodes.GETSTATIC -> this.newValue(Type.getType(((FieldInsnNode) insn).desc));
                case Opcodes.LDC -> ((LdcInsnNode) insn).cst instanceof Long || ((LdcInsnNode) insn).cst instanceof Double ? Taint.TWO : Taint.ONE;
                default -> Taint.ONE;
            };
            return this.policy.isSource(insn) ? new Taint(value.size, true) : value;
        }

        @Override
        public Taint copyOperation(AbstractInsnNode insn, Taint value) {
            return value;
        }

        @Override
        public Taint unaryOperation(AbstractInsnNode insn, Taint value) {
            int op = insn.getOpcode();
            if (op == Opcodes.GETFIELD) {
                Taint result = this.newValue(Type.getType(((FieldInsnNode) insn).desc));
                return this.policy.isSource(insn) ? new Taint(result.size, true) : result;
            }
            if (op == Opcodes.CHECKCAST) {
                return value;
            }
            return switch (op) {
                case Opcodes.I2L, Opcodes.I2D, Opcodes.L2D, Opcodes.F2L, Opcodes.F2D, Opcodes.D2L, Opcodes.LNEG, Opcodes.DNEG -> Taint.TWO;
                default -> Taint.ONE;
            };
        }

        @Override
        public Taint binaryOperation(AbstractInsnNode insn, Taint value1, Taint value2) {
            return switch (insn.getOpcode()) {
                case Opcodes.LALOAD, Opcodes.DALOAD, Opcodes.LADD, Opcodes.DADD, Opcodes.LSUB, Opcodes.DSUB, Opcodes.LMUL, Opcodes.DMUL,
                     Opcodes.LDIV, Opcodes.DDIV, Opcodes.LREM, Opcodes.DREM, Opcodes.LSHL, Opcodes.LSHR, Opcodes.LUSHR, Opcodes.LAND,
                     Opcodes.LOR, Opcodes.LXOR -> Taint.TWO;
                default -> Taint.ONE;
            };
        }

        @Override
        public Taint ternaryOperation(AbstractInsnNode insn, Taint value1, Taint value2, Taint value3) {
            return Taint.ONE;
        }

        @Override
        public Taint naryOperation(AbstractInsnNode insn, List<? extends Taint> values) {
            int op = insn.getOpcode();
            if (op == Opcodes.MULTIANEWARRAY) {
                return Taint.ONE;
            }
            String desc = op == Opcodes.INVOKEDYNAMIC ? ((InvokeDynamicInsnNode) insn).desc : ((MethodInsnNode) insn).desc;
            Taint result = this.newValue(Type.getReturnType(desc));
            return result != null && this.policy.isSource(insn) ? new Taint(result.size, true) : result;
        }

        @Override
        public void returnOperation(AbstractInsnNode insn, Taint value, Taint expected) {
        }

        @Override
        public Taint merge(Taint value1, Taint value2) {
            if (value1.equals(value2)) {
                return value1;
            }
            return new Taint(Math.min(value1.size, value2.size), value1.tainted || value2.tainted);
        }
    }
}
