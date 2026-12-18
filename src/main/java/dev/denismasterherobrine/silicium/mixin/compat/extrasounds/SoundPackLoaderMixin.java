package dev.denismasterherobrine.silicium.mixin.compat.extrasounds;

import dev.denismasterherobrine.silicium.compat.extrasounds.SharedSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.arbor.extrasoundsnext.mapping.SoundPackLoader", remap = false)
public abstract class SoundPackLoaderMixin {
    @Inject(method = "init()V", at = @At("TAIL"), require = 0)
    private static void silicium$share(CallbackInfo ci) {
        SharedSounds.built();
    }
}
