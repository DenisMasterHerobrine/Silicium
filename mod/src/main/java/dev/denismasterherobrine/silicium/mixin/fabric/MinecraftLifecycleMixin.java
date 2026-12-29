package dev.denismasterherobrine.silicium.mixin.fabric;

import dev.denismasterherobrine.silicium.Silicium;
import dev.denismasterherobrine.silicium.client.SiliciumClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftLifecycleMixin {
    @Shadow
    public ClientLevel level;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$constructed(CallbackInfo ci) {
        Silicium.loadComplete();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void silicium$ticked(CallbackInfo ci) {
        SiliciumClient.tick();
    }

    //? if >=1.20.5 {
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"))
    //?} else {
    /*@Inject(method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("HEAD"))
    *///?}
    private void silicium$leaving(CallbackInfo ci) {
        if (this.level != null) {
            SiliciumClient.loggedOut();
        }
    }
}
