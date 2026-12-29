package dev.denismasterherobrine.silicium.mixin.compat.extrasounds;

import dev.denismasterherobrine.silicium.compat.extrasounds.SharedSounds;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
    @Inject(method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Lnet/minecraft/client/sounds/SoundManager$Preparations;",
            at = @At("RETURN"))
    private void silicium$registered(CallbackInfoReturnable<?> cir) {
        if (cir.getReturnValue() instanceof SoundPreparationsAccess preparations) {
            SharedSounds.registered(preparations);
        }
    }
}
