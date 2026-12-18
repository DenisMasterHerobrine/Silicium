package dev.denismasterherobrine.silicium.intern;

import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

// Runs while classes are transformed: must not reference game classes.
public final class ConstructorArgs {
    private ConstructorArgs() {
    }

    public static String rewrite(ClassNode node, String desc, String helperOwner, String helperMethod, Map<Integer, String> slotToField) {
        MethodNode constructor = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("<init>") && method.desc.equals(desc)) {
                constructor = method;
            }
        }
        if (constructor == null) {
            return "constructor " + desc + " not found";
        }
        Type[] arguments = Type.getArgumentTypes(desc);
        InsnList code = new InsnList();
        for (Map.Entry<Integer, String> entry : slotToField.entrySet()) {
            int slot = entry.getKey();
            Type type = argumentAt(arguments, slot);
            if (type == null || type.getSort() != Type.OBJECT) {
                return "argument in slot " + slot + " is not an object";
            }
            if (!storesUnchanged(constructor, node.name, slot, entry.getValue())) {
                return "argument in slot " + slot + " is not stored in " + entry.getValue();
            }
            code.add(new VarInsnNode(Opcodes.ALOAD, slot));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, helperOwner, helperMethod, "(Ljava/lang/Object;)Ljava/lang/Object;", false));
            code.add(new TypeInsnNode(Opcodes.CHECKCAST, type.getInternalName()));
            code.add(new VarInsnNode(Opcodes.ASTORE, slot));
        }
        constructor.instructions.insert(code);
        return null;
    }

    private static Type argumentAt(Type[] arguments, int slot) {
        int current = 1;
        for (Type argument : arguments) {
            if (current == slot) {
                return argument;
            }
            current += argument.getSize();
        }
        return null;
    }

    private static boolean storesUnchanged(MethodNode constructor, String owner, int slot, String field) {
        boolean stored = false;
        for (AbstractInsnNode insn : constructor.instructions) {
            if (insn instanceof VarInsnNode store && store.getOpcode() == Opcodes.ASTORE && store.var == slot) {
                return false;
            }
            if (insn instanceof VarInsnNode load && load.getOpcode() == Opcodes.ALOAD && load.var == slot
                    && next(insn) instanceof FieldInsnNode put && put.getOpcode() == Opcodes.PUTFIELD && put.owner.equals(owner)
                    && put.name.equals(field)) {
                stored = true;
            }
        }
        return stored;
    }

    private static AbstractInsnNode next(AbstractInsnNode insn) {
        AbstractInsnNode next = insn.getNext();
        while (next != null && next.getOpcode() < 0) {
            next = next.getNext();
        }
        return next;
    }
}
