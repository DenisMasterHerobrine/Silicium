package dev.denismasterherobrine.silicium.mixin.compat.tacz;

import dev.denismasterherobrine.silicium.compat.tacz.TaczSounds;
import net.minecraft.client.sounds.SoundBufferLibrary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
    @Inject(method = "clear", at = @At("HEAD"))
    private void silicium$clearTaczBuffers(CallbackInfo ci) {
        TaczSounds.engineCleared();
    }
}
