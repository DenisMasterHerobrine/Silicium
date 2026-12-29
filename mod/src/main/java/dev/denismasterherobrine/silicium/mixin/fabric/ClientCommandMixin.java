package dev.denismasterherobrine.silicium.mixin.fabric;

import dev.denismasterherobrine.silicium.client.FabricCommands;
import dev.denismasterherobrine.silicium.client.SiliciumClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientCommandMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void silicium$ownCommand(String command, CallbackInfo ci) {
        if (command.equals("silicium") || command.startsWith("silicium ")) {
            ci.cancel();
            FabricCommands.run(command);
        }
    }

    @Inject(method = "handleLogin", at = @At("RETURN"))
    private void silicium$joined(CallbackInfo ci) {
        SiliciumClient.loggedIn();
    }
}
