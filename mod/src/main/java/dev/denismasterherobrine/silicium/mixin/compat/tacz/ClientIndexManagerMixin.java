package dev.denismasterherobrine.silicium.mixin.compat.tacz;

import dev.denismasterherobrine.silicium.compat.tacz.TaczDisplays;
import dev.denismasterherobrine.silicium.compat.tacz.TaczFiles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.tacz.guns.client.resource.ClientIndexManager", remap = false)
public abstract class ClientIndexManagerMixin {
    @Inject(method = "reload()V", at = @At("HEAD"), require = 0)
    private static void silicium$start(CallbackInfo ci) {
        TaczDisplays.reload(true);
    }

    @Inject(method = "reload()V", at = @At("TAIL"), require = 0)
    private static void silicium$end(CallbackInfo ci) {
        TaczDisplays.reload(false);
        TaczFiles.indexesBuilt();
    }
}
