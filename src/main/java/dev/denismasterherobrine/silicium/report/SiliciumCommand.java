package dev.denismasterherobrine.silicium.report;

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
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeManager;

public final class SiliciumCommand {
    private SiliciumCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> create(int permission, Executor mainThread,
                                                                    Supplier<MinecraftServer> server,
                                                                    Supplier<RecipeManager> clientRecipes) {
        return Commands.literal("silicium")
                .requires(source -> source.hasPermission(permission))
                .executes(ctx -> status(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("gc").executes(ctx -> gc(ctx.getSource(), mainThread)))
                .then(Commands.literal("report").executes(ctx -> report(ctx.getSource(), mainThread, server, clientRecipes)))
                .then(Commands.literal("alloc")
                        .executes(ctx -> alloc(ctx.getSource(), mainThread, 30))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(5, 600))
                                .executes(ctx -> alloc(ctx.getSource(), mainThread, IntegerArgumentType.getInteger(ctx, "seconds")))));
    }

    private static int alloc(CommandSourceStack source, Executor mainThread, int seconds) {
        Recording recording;
        try {
            recording = AllocationReport.start();
        } catch (Throwable t) {
            source.sendFailure(Component.literal("Silicium: Flight Recorder is not available: " + t.getMessage()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Silicium: recording allocations for " + seconds + " s..."), false);
        String name = "command-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        Background.schedule(() -> {
            try {
                AllocationReport.Summary summary = AllocationReport.stop(recording, name);
                mainThread.execute(() -> {
                    for (String line : summary.topLines()) {
                        source.sendSuccess(() -> Component.literal(line), false);
                    }
                    source.sendSuccess(() -> fileLink("Silicium: full profile in ", summary.file()), false);
                });
            } catch (Exception e) {
                mainThread.execute(() -> source.sendFailure(Component.literal("Silicium: allocation profile failed: " + e.getMessage())));
            }
        }, seconds, TimeUnit.SECONDS);
        return 1;
    }

    private static Component fileLink(String text, Path file) {
        String path = file.toAbsolutePath().toString();
        return Component.literal(text).append(Component.literal(file.getFileName().toString()).withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, path))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(path)))));
    }

    private static int status(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("Silicium").withStyle(ChatFormatting.AQUA), false);
        for (String line : MemoryReport.statusLines()) {
            source.sendSuccess(() -> Component.literal("  " + line), false);
        }
        return 1;
    }

    private static int gc(CommandSourceStack source, Executor mainThread) {
        CompletableFuture.supplyAsync(() -> {
            MemorySnapshot before = MemorySnapshot.take();
            MemorySnapshot after = MemorySnapshot.afterGc();
            return new MemorySnapshot[] {before, after};
        }).thenAcceptAsync(result -> source.sendSuccess(() -> Component.literal(
                "Heap: " + MemorySnapshot.mb(result[0].heapUsed()) + " -> " + MemorySnapshot.mb(result[1].heapUsed())
                        + " after GC (committed " + MemorySnapshot.mb(result[0].heapCommitted()) + " -> "
                        + MemorySnapshot.mb(result[1].heapCommitted()) + ")"), false), mainThread);
        return 1;
    }

    private static int report(CommandSourceStack source, Executor mainThread, Supplier<MinecraftServer> server,
                              Supplier<RecipeManager> clientRecipes) {
        source.sendSuccess(() -> Component.literal("Silicium: collecting memory report..."), false);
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
                source.sendFailure(Component.literal("Silicium: report failed: " + error.getMessage()));
                return;
            }
            source.sendSuccess(() -> fileLink("Silicium: report written to ", file), false);
        }, mainThread);
        return 1;
    }
}
