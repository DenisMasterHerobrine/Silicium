package dev.denismasterherobrine.silicium.mixin.probe;

import dev.denismasterherobrine.silicium.report.PeakProbe;
import net.minecraft.client.resources.model.ModelBakery;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelBakery.class)
public abstract class ModelBakeryProbeMixin {
    @Inject(method = "<init>", at = @At(value = "FIELD", target = "Lnet/minecraft/client/resources/model/ModelBakery;modelResources:Ljava/util/Map;",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void silicium$parsed(CallbackInfo ci) {
        PeakProbe.milestone("models-parsed");
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$built(CallbackInfo ci) {
        PeakProbe.milestone("bakery-built");
    }

    @Inject(method = "bakeModels", at = @At("RETURN"))
    private void silicium$baked(CallbackInfo ci) {
        PeakProbe.milestone("models-baked");
    }
}
