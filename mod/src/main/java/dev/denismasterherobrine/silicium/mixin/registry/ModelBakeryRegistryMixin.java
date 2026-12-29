package dev.denismasterherobrine.silicium.mixin.registry;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.registry.CompactModelRegistry;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelBakery.class)
public abstract class ModelBakeryRegistryMixin {
    @Shadow
    @Final
    @Mutable
    private Map<ModelResourceLocation, BakedModel> bakedTopLevelModels;

    @Shadow
    @Final
    @Mutable
    private Map<ModelResourceLocation, UnbakedModel> topLevelModels;

    @Inject(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/resources/model/ModelBakery;bakedTopLevelModels:Ljava/util/Map;"))
    private void silicium$compactRegistry(CallbackInfo ci) {
        if (FeatureManager.isEnabled(Feature.COMPACT_MODEL_REGISTRY) && this.bakedTopLevelModels.isEmpty()) {
            this.bakedTopLevelModels = new CompactModelRegistry<>();
        }
    }

    @Inject(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/resources/model/ModelBakery;topLevelModels:Ljava/util/Map;"))
    private void silicium$compactTopLevel(CallbackInfo ci) {
        if (FeatureManager.isEnabled(Feature.COMPACT_MODEL_REGISTRY) && this.topLevelModels.getClass() == HashMap.class
                && this.topLevelModels.isEmpty()) {
            this.topLevelModels = new CompactModelRegistry<>();
        }
    }
}
