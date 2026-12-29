package dev.denismasterherobrine.silicium.mixin.fabric;

import net.minecraft.commands.CommandBuildContext;
import com.mojang.brigadier.CommandDispatcher;
import dev.denismasterherobrine.silicium.Silicium;
import dev.denismasterherobrine.silicium.platform.Platform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Commands.class)
public abstract class CommandsMixin {
    //? if >=26.4 {
    /*@Inject(method = "registerVanillaCommands", at = @At("RETURN"))
    private static void silicium$register(CommandDispatcher<CommandSourceStack> dispatcher, Commands.CommandSelection selection,
                                          CommandBuildContext context, CallbackInfo ci) {
        if (!Platform.client()) {
            dispatcher.register(Silicium.serverCommand());
        }
    }
    *///?} else {
    @Shadow
    @Final
    private CommandDispatcher<CommandSourceStack> dispatcher;

    @Inject(method = "<init>*", at = @At("RETURN"))
    private void silicium$register(CallbackInfo ci) {
        if (!Platform.client()) {
            this.dispatcher.register(Silicium.serverCommand());
        }
    }
    //?}
}
