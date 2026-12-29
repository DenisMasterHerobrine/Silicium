package dev.denismasterherobrine.silicium.ingredient;

//? if <1.21.4 {
import dev.denismasterherobrine.silicium.analysis.AccessorCalls;
import dev.denismasterherobrine.silicium.analysis.MergedClasses;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.analysis.ValueUseCheck;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// What other mods' mixins do with the item lists of Ingredient. ASM only, no game classes.
final class IngredientUse {
    private IngredientUse() {
    }

    // Null if none of it can notice that a list was released.
    static String problem(MergedClasses.Merged merged, Set<String> fields, Set<String> guarded) {
        ClassNode node = merged.node();
        if (merged.innerClassFields() == null) {
            return "the inner classes of a mixin into Ingredient could not be read";
        }
        for (String field : fields) {
            if (merged.innerClassFields().contains(field)) {
                return "an inner class of a mixin into Ingredient uses Ingredient." + field;
            }
        }
        for (MethodNode method : node.methods) {
            String mixin = MixinIntrospector.mergedBy(method);
            if (mixin == null || MixinIntrospector.isOwn(mixin) || guarded.contains(method.name + method.desc)) {
                continue;
            }
            String field = usedField(node, method, fields);
            if (field == null) {
                continue;
            }
            String where = mixin.replace('/', '.') + "." + method.name;
            AccessorCalls.Kind accessor = AccessorCalls.kind(node, method);
            if (accessor != null) {
                String problem = AccessorCalls.check(mixin.replace('.', '/'), method, accessor);
                if (problem != null) {
                    return where + " is an accessor for Ingredient." + field + ": " + problem;
                }
            } else if (!MixinIntrospector.onlyCalledFrom(node, method, guarded) && !onlyTestsOrClears(node, method, fields)) {
                return where + " uses Ingredient." + field + " outside of getItems and getStackingIds";
            }
        }
        return null;
    }

    private static String usedField(ClassNode node, MethodNode method, Set<String> fields) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode field && field.owner.equals(node.name) && fields.contains(field.name)) {
                return field.name;
            }
        }
        return null;
    }

    // Only compares the lists with null, or sets them to null: both also happen before a list was ever computed.
    private static boolean onlyTestsOrClears(ClassNode node, MethodNode method, Set<String> fields) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() == Opcodes.PUTFIELD && insn instanceof FieldInsnNode field && field.owner.equals(node.name)
                    && fields.contains(field.name) && MixinIntrospector.previous(insn).getOpcode() != Opcodes.ACONST_NULL) {
                return false;
            }
        }
        return ValueUseCheck.check(node, List.of(method), new ValueUseCheck.Policy() {
            @Override
            public boolean isSource(AbstractInsnNode insn) {
                return insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field && field.owner.equals(node.name)
                        && fields.contains(field.name);
            }

            @Override
            public boolean allowedReceiver(MethodInsnNode call) {
                return false;
            }
        }) == null;
    }
}
//?}
