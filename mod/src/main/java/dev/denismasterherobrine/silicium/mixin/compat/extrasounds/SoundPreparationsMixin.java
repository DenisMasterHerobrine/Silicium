package dev.denismasterherobrine.silicium.mixin.compat.extrasounds;

import dev.denismasterherobrine.silicium.compat.extrasounds.SharedSounds;
import net.minecraft.client.resources.sounds.SoundEventRegistration;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.sounds.SoundManager$Preparations")
public abstract class SoundPreparationsMixin {
    @Inject(method = "listResources", at = @At("RETURN"))
    private void silicium$registerShared(CallbackInfo ci) {
        SharedSounds.register((SoundPreparationsAccess) this);
    }

    @Inject(method = "handleRegistration", at = @At("HEAD"))
    private void silicium$beforeRegistration(ResourceLocation event, SoundEventRegistration registration, CallbackInfo ci) {
        SharedSounds.beforeRegistration((SoundPreparationsAccess) this, event, registration);
    }
}
