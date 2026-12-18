package dev.denismasterherobrine.silicium.model;

import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.objectweb.asm.tree.ClassNode;

// Runs while classes are transformed: must not reference game classes.
public final class BakeryAccessExtension implements IExtension {
    private static final String MODEL_BAKERY = "net/minecraft/client/resources/model/ModelBakery";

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
        if (node.name.equals(MODEL_BAKERY)) {
            ModelBakeryAccessGuard.record(BakeryMapUse.classify(node, ModelBakeryAccessGuard.TRIMMABLE_FIELDS));
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }
}
