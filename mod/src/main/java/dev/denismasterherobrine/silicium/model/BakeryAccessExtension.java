package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import java.util.Set;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.objectweb.asm.tree.ClassNode;

// Runs while classes are transformed: must not reference game classes.
public final class BakeryAccessExtension implements SiliciumExtension {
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
            Set<String> innerClassFields;
            try {
                innerClassFields = MixinIntrospector.innerClassFields(context);
            } catch (ReflectiveOperationException | RuntimeException e) {
                innerClassFields = null;
            }
            ModelBakeryAccessGuard.record(BakeryMapUse.classify(node, ModelBakeryAccessGuard.TRIMMABLE_FIELDS, Set.of("<init>", "getModel"), innerClassFields));
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(MODEL_BAKERY);
    }
}
