package dev.denismasterherobrine.silicium.mixin.compat.tacz;

import dev.denismasterherobrine.silicium.compat.tacz.TaczDisplays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.tacz.guns.client.resource.GunDisplayInstance", remap = false)
public abstract class GunDisplayInstanceMixin {
    @Inject(method = "create(Lcom/tacz/guns/client/resource/pojo/display/gun/GunDisplay;)Lcom/tacz/guns/client/resource/GunDisplayInstance;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void silicium$reuse(@Coerce Object description, CallbackInfoReturnable<Object> cir) {
        Object built = TaczDisplays.reuse(description);
        if (built != null) {
            cir.setReturnValue(built);
        }
    }

    @Inject(method = "create(Lcom/tacz/guns/client/resource/pojo/display/gun/GunDisplay;)Lcom/tacz/guns/client/resource/GunDisplayInstance;",
            at = @At("RETURN"), require = 0)
    private static void silicium$built(@Coerce Object description, CallbackInfoReturnable<Object> cir) {
        TaczDisplays.built(description, cir.getReturnValue());
    }
}
