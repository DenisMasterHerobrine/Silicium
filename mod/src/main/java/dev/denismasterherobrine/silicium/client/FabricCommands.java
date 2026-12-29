package dev.denismasterherobrine.silicium.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.denismasterherobrine.silicium.report.SiliciumCommand;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

// /silicium on Fabric clients: run here instead of being sent to the server.
public final class FabricCommands {
    private static CommandDispatcher<SiliciumCommand.Output> dispatcher;

    private FabricCommands() {
    }

    public static void run(String command) {
        SiliciumCommand.Output output = new SiliciumCommand.Output() {
            @Override
            public void success(Component message) {
                show(message);
            }

            @Override
            public void failure(Component message) {
                show(Component.empty().append(message).withStyle(ChatFormatting.RED));
            }
        };
        if (dispatcher == null) {
            dispatcher = new CommandDispatcher<>();
            dispatcher.register(SiliciumClient.<SiliciumCommand.Output>command(source -> source));
        }
        try {
            dispatcher.execute(command, output);
        } catch (CommandSyntaxException e) {
            output.failure(Component.literal(e.getMessage()));
        }
    }

    private static void show(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            //? if >=26.1 {
            /*minecraft.player.sendSystemMessage(message);
            *///?} else {
            minecraft.player.displayClientMessage(message, false);
            //?}
        }
    }
}
