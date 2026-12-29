package dev.denismasterherobrine.silicium.mixin.reload;

//? if compat {
import dev.denismasterherobrine.silicium.compat.fusion.FusionCompat;
//?}
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
//? if bakery {
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
//?}
import dev.denismasterherobrine.silicium.quad.ModelPartInterner;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelManager.class)
public abstract class ModelManagerReloadMixin {
    @Inject(method = "reload", at = @At("HEAD"))
    private void silicium$reloadStarted(CallbackInfoReturnable<?> cir) {
        //? if bakery {
        ModelTrimmer.trimPending();
        //?}
        if (MemoryGovernor.lowRamMode()) {
            QuadCompression.compressPending();
        }
        QuadDeduplicator.begin();
        ModelPartInterner.begin();
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void silicium$reloadApplied(CallbackInfo ci) {
        QuadDeduplicator.end();
        ModelPartInterner.end();
        //? if compat {
        FusionCompat.reloaded();
        //?}
    }
}
