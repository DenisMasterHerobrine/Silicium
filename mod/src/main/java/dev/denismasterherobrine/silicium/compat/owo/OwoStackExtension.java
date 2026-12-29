package dev.denismasterherobrine.silicium.compat.owo;

import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class OwoStackExtension implements SiliciumExtension {
    private static final String ITEM_STACK = "net/minecraft/world/item/ItemStack";
    private static final String OWO_MIXIN = "io.wispforest.owo.mixin.ext.ItemStackMixin";
    private static final String DERIVED_MAP = "io/wispforest/owo/ext/DerivedComponentMap";
    private static final String HANDLER_DESC = "(Lnet/minecraft/world/level/ItemLike;ILnet/minecraft/core/component/PatchedDataComponentMap;"
            + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final String OWN_CLASS = "dev/denismasterherobrine/silicium/compat/owo/OwoCompat";

    private static volatile String guarded;

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
    }

    @Override
    public void postApply(ITargetClassContext context) {
        ClassNode node = context.getClassNode();
        if (!ITEM_STACK.equals(node.name) || FeatureManager.isRuntimeDisabled(Feature.OWO_COMPAT)) {
            return;
        }
        boolean owoMerged = false;
        int found = 0;
        MethodNode handler = null;
        for (MethodNode method : node.methods) {
            if (!OWO_MIXIN.equals(MixinIntrospector.mergedBy(method))) {
                continue;
            }
            owoMerged = true;
            if (method.name.endsWith("injectDerivedComponentMap") && HANDLER_DESC.equals(method.desc) && wrapsComponents(method)) {
                handler = method;
                found++;
            }
        }
        if (found != 1) {
            if (owoMerged) {
                FeatureManager.disableAtRuntime(Feature.OWO_COMPAT, "owo-lib's ItemStack handler was not found in the expected form");
            }
            return;
        }
        LabelNode proceed = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWN_CLASS, "skipDerivedComponents", "()Z", false));
        guard.add(new JumpInsnNode(Opcodes.IFEQ, proceed));
        guard.add(new InsnNode(Opcodes.RETURN));
        guard.add(proceed);
        handler.instructions.insert(guard);
        guarded = handler.name;
    }

    private static boolean wrapsComponents(MethodNode method) {
        boolean creates = false;
        boolean stores = false;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW && type.desc.equals(DERIVED_MAP)) {
                creates = true;
            } else if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD && field.owner.equals(ITEM_STACK)
                    && field.desc.equals("L" + DERIVED_MAP + ";")) {
                stores = true;
            }
        }
        return creates && stores;
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(ITEM_STACK);
    }

    public static String guardedHandler() {
        return guarded;
    }
}
