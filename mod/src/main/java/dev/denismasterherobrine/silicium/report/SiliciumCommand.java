package dev.denismasterherobrine.silicium.report;

import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.ArgumentType;
import java.util.function.Predicate;
import java.util.function.Function;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.denismasterherobrine.silicium.core.Background;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import jdk.jfr.Recording;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeManager;

public final class SiliciumCommand {
    private SiliciumCommand() {
    }

    public interface Output {
        void success(Component message);

        void failure(Component message);
    }

    public static Output output(CommandSourceStack source) {
        return new Output() {
            @Override
            public void success(Component message) {
                source.sendSuccess(() -> message, false);
            }

            @Override
            public void failure(Component message) {
                source.sendFailure(message);
            }
        };
    }

    public static Predicate<CommandSourceStack> gameMaster() {
        //? if >=1.21.11 {
        /*// Since 26.4 the game only accepts its own kind of requirement.
        return Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
                net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
        *///?} else {
        return source -> source.hasPermission(2);
        //?}
    }

    private static ArgumentType<Integer> seconds() {
        //? if >=26.4 {
        /*// The game only accepts its own argument types now.
        return net.minecraft.commands.arguments.IntegerArgument.integer(5, 600);
        *///?} else {
        return IntegerArgumentType.integer(5, 600);
        //?}
    }

    public static <S> LiteralArgumentBuilder<S> create(Predicate<S> allowed, Function<S, Output> output, Executor mainThread,
                                                       Supplier<MinecraftServer> server, Supplier<RecipeManager> clientRecipes) {
        LiteralArgumentBuilder<S> root = LiteralArgumentBuilder.literal("silicium");
        if (allowed != null) {
            root.requires(allowed);
        }
        return root
                .executes(ctx -> status(output.apply(ctx.getSource())))
                .then(LiteralArgumentBuilder.<S>literal("status").executes(ctx -> status(output.apply(ctx.getSource()))))
                .then(LiteralArgumentBuilder.<S>literal("gc").executes(ctx -> gc(output.apply(ctx.getSource()), mainThread)))
                .then(LiteralArgumentBuilder.<S>literal("report")
                        .executes(ctx -> report(output.apply(ctx.getSource()), mainThread, server, clientRecipes)))
                .then(LiteralArgumentBuilder.<S>literal("alloc")
                        .executes(ctx -> alloc(output.apply(ctx.getSource()), mainThread, 30))
                        .then(RequiredArgumentBuilder.<S, Integer>argument("seconds", seconds())
                                .executes(ctx -> alloc(output.apply(ctx.getSource()), mainThread, ctx.getArgument("seconds", Integer.class)))));
    }

    private static int alloc(Output source, Executor mainThread, int seconds) {
        Recording recording;
        try {
            recording = AllocationReport.start();
        } catch (Throwable t) {
            source.failure(Component.literal("Silicium: Flight Recorder is not available: " + t.getMessage()));
            return 0;
        }
        source.success(Component.literal("Silicium: recording allocations for " + seconds + " s..."));
        String name = "command-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        Background.schedule(() -> {
            try {
                AllocationReport.Summary summary = AllocationReport.stop(recording, name);
                mainThread.execute(() -> {
                    for (String line : summary.topLines()) {
                        source.success(Component.literal(line));
                    }
                    source.success(fileLink("Silicium: full profile in ", summary.file()));
                });
            } catch (Exception e) {
                mainThread.execute(() -> source.failure(Component.literal("Silicium: allocation profile failed: " + e.getMessage())));
            }
        }, seconds, TimeUnit.SECONDS);
        return 1;
    }

    private static Component fileLink(String text, Path file) {
        String path = file.toAbsolutePath().toString();
        return Component.literal(text).append(Component.literal(file.getFileName().toString()).withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withUnderlined(true)
                //? if >=1.21.5 {
                /*.withClickEvent(new ClickEvent.OpenFile(path))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(path)))));
                *///?} else {
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, path))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(path)))));
                //?}
    }

    private static int status(Output source) {
        source.success(Component.literal("Silicium").withStyle(ChatFormatting.AQUA));
        for (String line : MemoryReport.statusLines()) {
            source.success(Component.literal("  " + line));
        }
        return 1;
    }

    private static int gc(Output source, Executor mainThread) {
        CompletableFuture.supplyAsync(() -> {
            MemorySnapshot before = MemorySnapshot.take();
            MemorySnapshot after = MemorySnapshot.afterGc();
            return new MemorySnapshot[] {before, after};
        }).thenAcceptAsync(result -> source.success(Component.literal(
                "Heap: " + MemorySnapshot.mb(result[0].heapUsed()) + " -> " + MemorySnapshot.mb(result[1].heapUsed())
                        + " after GC (committed " + MemorySnapshot.mb(result[0].heapCommitted()) + " -> "
                        + MemorySnapshot.mb(result[1].heapCommitted()) + ")")), mainThread);
        return 1;
    }

    private static int report(Output source, Executor mainThread, Supplier<MinecraftServer> server,
                              Supplier<RecipeManager> clientRecipes) {
        source.success(Component.literal("Silicium: collecting memory report..."));
        MinecraftServer srv = server.get();
        RecipeManager recipes = clientRecipes.get();
        CompletableFuture.supplyAsync(() -> {
            try {
                return MemoryReport.write(srv, recipes);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).whenCompleteAsync((Path file, Throwable error) -> {
            if (error != null) {
                source.failure(Component.literal("Silicium: report failed: " + error.getMessage()));
                return;
            }
            source.success(fileLink("Silicium: report written to ", file));
        }, mainThread);
        return 1;
    }
}
