package dev.denismasterherobrine.silicium.mixin.fabric;

import dev.denismasterherobrine.silicium.Silicium;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class ServerLifecycleMixin {
    @Inject(method = "runServer", at = @At("HEAD"))
    private void silicium$starting(CallbackInfo ci) {
        if (!Platform.client()) {
            Silicium.loadComplete();
        }
    }

    @Inject(method = "runServer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;initServer()Z", shift = At.Shift.AFTER))
    private void silicium$started(CallbackInfo ci) {
        Silicium.serverStarted((MinecraftServer) (Object) this);
    }

    @Inject(method = "stopServer", at = @At("RETURN"))
    private void silicium$stopped(CallbackInfo ci) {
        Silicium.serverStopped((MinecraftServer) (Object) this);
    }

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void silicium$ticked(BooleanSupplier hasTime, CallbackInfo ci) {
        if (!Platform.client()) {
            Silicium.serverTick((MinecraftServer) (Object) this);
        }
    }
}
