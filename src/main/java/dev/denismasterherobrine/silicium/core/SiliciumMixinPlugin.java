package dev.denismasterherobrine.silicium.core;

import dev.denismasterherobrine.silicium.analysis.CompatProbes;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.compat.continuity.ContinuityCheck;
import dev.denismasterherobrine.silicium.model.ModelBakeryAccessGuard;
import dev.denismasterherobrine.silicium.prune.PruneHooks;
import dev.denismasterherobrine.silicium.texture.NativeImagePixelsRewriter;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class SiliciumMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PACKAGE = "dev.denismasterherobrine.silicium.mixin.";

    @Override
    public void onLoad(String mixinPackage) {
        SiliciumBootstrap.start(true);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.startsWith(MIXIN_PACKAGE)) {
            return true;
        }
        Feature feature = Feature.forMixin(mixinClassName.substring(MIXIN_PACKAGE.length()));
        // Never decide from the analysis result: it may not be ready yet.
        return feature == null || SiliciumBootstrap.mixinsApplied(feature);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        String target = targetClassName.replace('.', '/');
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "prune.")) {
            try {
                PruneHooks.applied(targetClass, mixinClassName);
            } catch (RuntimeException e) {
                FeatureManager.disableAtRuntime(Feature.ASSET_PRUNING, "checking " + targetClassName + " failed: " + e);
            }
            return;
        }
        if (mixinClassName.endsWith(".continuity.ModelWrappingHandlerMixin")) {
            ContinuityCheck.applied(targetClass);
            return;
        }
        try {
            if (target.equals(CompatProbes.NATIVE_IMAGE) && mixinClassName.endsWith(".NativeImageMixin")) {
                NativeImagePixelsRewriter.Result result = NativeImagePixelsRewriter.rewrite(targetClass);
                if (!result.problems().isEmpty()) {
                    FeatureManager.disableAtRuntime(Feature.SPRITE_COMPRESSION,
                            "unexpected NativeImage bytecode after all mixins were applied: " + String.join("; ", result.problems()));
                }
            } else if (target.equals(CompatProbes.MODEL_BAKERY) && mixinClassName.endsWith(".ModelBakeryMixin")
                    && !SiliciumBootstrap.bakeryAccessClassified()) {
                ModelBakeryAccessGuard.recordForeignAccess(MixinIntrospector.foreignFieldAccess(
                        targetClass, CompatProbes.MODEL_BAKERY, ModelBakeryAccessGuard.TRIMMABLE_FIELDS));
            }
        } catch (RuntimeException e) {
            Feature feature = target.equals(CompatProbes.NATIVE_IMAGE) ? Feature.SPRITE_COMPRESSION : Feature.MODEL_BAKERY_TRIM;
            FeatureManager.disableAtRuntime(feature, "post-processing " + targetClassName + " failed: " + e);
        }
    }
}
