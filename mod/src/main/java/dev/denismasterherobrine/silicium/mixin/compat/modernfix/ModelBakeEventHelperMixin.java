package dev.denismasterherobrine.silicium.mixin.compat.modernfix;

import dev.denismasterherobrine.silicium.compat.modernfix.ModernFixModelSets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
// Renamed in ModernFix 5.29.
@Mixin(targets = {"org.embeddedt.modernfix.neoforge.dynresources.ModelBakeEventHelper",
        "org.embeddedt.modernfix.forge.dynresources.ModelBakeEventHelper_NeoForge"}, remap = false)
public abstract class ModelBakeEventHelperMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$track(CallbackInfo ci) {
        ModernFixModelSets.helperCreated(this);
    }
}
