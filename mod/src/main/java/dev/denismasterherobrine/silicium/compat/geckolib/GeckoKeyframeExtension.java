package dev.denismasterherobrine.silicium.compat.geckolib;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import dev.denismasterherobrine.silicium.intern.ConstructorArgs;
import java.util.Map;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class GeckoKeyframeExtension implements SiliciumExtension {
    private static final String KEYFRAME = "software/bernie/geckolib/animation/keyframe/Keyframe";
    private static final String DESC = "(DLsoftware/bernie/geckolib/loading/math/MathValue;Lsoftware/bernie/geckolib/loading/math/MathValue;"
            + "Lsoftware/bernie/geckolib/animation/EasingType;Ljava/util/List;)V";
    private static final String HELPER = "dev/denismasterherobrine/silicium/compat/geckolib/GeckoKeyframes";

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
        if (!KEYFRAME.equals(node.name) || FeatureManager.isRuntimeDisabled(Feature.GECKOLIB_COMPAT)) {
            return;
        }
        String problem = ConstructorArgs.rewrite(node, DESC, HELPER, "value", Map.of(3, "startValue", 4, "endValue"));
        if (problem != null) {
            FeatureManager.disableAtRuntime(Feature.GECKOLIB_COMPAT, "GeckoLib's Keyframe changed: " + problem);
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(KEYFRAME);
    }
}
