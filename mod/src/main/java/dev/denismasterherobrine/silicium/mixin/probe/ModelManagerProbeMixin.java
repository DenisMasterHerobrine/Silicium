package dev.denismasterherobrine.silicium.mixin.probe;

import dev.denismasterherobrine.silicium.report.PeakProbe;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelManager.class)
public abstract class ModelManagerProbeMixin {
    @Inject(method = "reload", at = @At("HEAD"))
    private void silicium$reloadStarted(CallbackInfoReturnable<?> cir) {
        PeakProbe.milestone("reload-started");
    }

    @Inject(method = "loadModels", at = @At("RETURN"))
    private void silicium$loaded(CallbackInfoReturnable<?> cir) {
        PeakProbe.milestone("models-loaded");
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void silicium$applied(CallbackInfo ci) {
        PeakProbe.milestone("models-applied");
    }
}
