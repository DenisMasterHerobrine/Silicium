package dev.denismasterherobrine.silicium.compat.azurelib;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import dev.denismasterherobrine.silicium.intern.ConstructorArgs;
import java.util.Map;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class AzureKeyframeExtension implements SiliciumExtension {
    private static final String HELPER = "dev/denismasterherobrine/silicium/compat/azurelib/AzureKeyframes";
    private static final String LEGACY_KEYFRAME = "/core/keyframe/Keyframe";
    private static final String KEYFRAME = "/animation/controller/keyframe/AzKeyframe";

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
        String root = AzureKeyframes.root(node.name);
        if (root == null || !node.name.endsWith(LEGACY_KEYFRAME) && !node.name.endsWith(KEYFRAME)
                || FeatureManager.isRuntimeDisabled(Feature.AZURELIB_COMPAT)) {
            return;
        }
        String desc = constructor(node, "L" + root + "/core/math/IValue;");
        String problem = desc == null ? "no (double, IValue, IValue, easing, List) constructor"
                : ConstructorArgs.rewrite(node, desc, HELPER, "value", Map.of(3, "startValue", 4, "endValue"));
        if (problem != null) {
            FeatureManager.disableAtRuntime(Feature.AZURELIB_COMPAT, "AzureLib's " + node.name.replace('/', '.') + " changed: " + problem);
        }
    }

    private static String constructor(ClassNode node, String value) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("<init>")) {
                continue;
            }
            Type[] args = Type.getArgumentTypes(method.desc);
            if (args.length == 5 && args[0] == Type.DOUBLE_TYPE && args[1].getDescriptor().equals(value) && args[2].getDescriptor().equals(value)
                    && args[3].getSort() == Type.OBJECT && args[4].getDescriptor().equals("Ljava/util/List;")) {
                return method.desc;
            }
        }
        return null;
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return AzureKeyframes.root(internalName) == null || !internalName.endsWith(LEGACY_KEYFRAME) && !internalName.endsWith(KEYFRAME);
    }
}
