package dev.denismasterherobrine.silicium.mixin.fabric;

import dev.denismasterherobrine.silicium.Silicium;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class PlayerListReloadMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Inject(method = "reloadResources", at = @At("RETURN"))
    private void silicium$reloaded(CallbackInfo ci) {
        Silicium.dataReloaded(this.server);
    }
}
