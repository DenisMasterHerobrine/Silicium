package dev.denismasterherobrine.silicium.mixin.entitymodel;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.share.PolygonSharing;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.Cube.class)
public abstract class ModelPartCubeMixin {
    @Shadow
    @Final
    public ModelPart.Polygon[] polygons;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$shareFaces(CallbackInfo ci) {
        if (FeatureManager.isEnabled(Feature.ENTITY_MODEL_SHARING)) {
            PolygonSharing.share(this.polygons);
        }
    }
}
