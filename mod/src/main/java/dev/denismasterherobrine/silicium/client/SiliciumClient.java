package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.language.TranslationPacking;
import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import dev.denismasterherobrine.silicium.language.TranslationSelfTest;
import dev.denismasterherobrine.silicium.search.TextIndex;
import dev.denismasterherobrine.silicium.search.SearchSelfTest;
import dev.denismasterherobrine.silicium.modules.ClientCompatModules;
import net.minecraft.world.item.crafting.RecipeManager;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
//? if >=1.21.11 {
/*import dev.denismasterherobrine.silicium.animation.AnimationSheet;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.share.PolygonSharing;
*///?}
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.HeapAdvisor;
import dev.denismasterherobrine.silicium.jvm.MixinDataRelease;
import dev.denismasterherobrine.silicium.jvm.NativeTrim;
//? if lambdas {
/*import dev.denismasterherobrine.silicium.lambda.LambdaPatching;
*///?}
import dev.denismasterherobrine.silicium.lazy.LazyFieldExtension;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.report.Benchmark;
import dev.denismasterherobrine.silicium.report.CallerSampler;
import dev.denismasterherobrine.silicium.report.MemoryReport;
import dev.denismasterherobrine.silicium.report.PeakProbe;
import dev.denismasterherobrine.silicium.report.Probes;
import dev.denismasterherobrine.silicium.report.SiliciumCommand;
import dev.denismasterherobrine.silicium.scandata.ScanDataRelease;
import dev.denismasterherobrine.silicium.shape.ShapeSharing;
import dev.denismasterherobrine.silicium.sound.SoundRelease;
import dev.denismasterherobrine.silicium.state.StateCodecSelfTest;
import dev.denismasterherobrine.silicium.texture.ImageEviction;
import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//? if neoforge {
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
//?} elif forge {
/*import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
*///?}

//? if fabric {
/*public final class SiliciumClient implements net.fabricmc.api.ClientModInitializer {
*///?} else {
public final class SiliciumClient {
//?}
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static int worldTicks;

    //? if fabric {
    /*@Override
    public void onInitializeClient() {
        init();
    }
    *///?} else {
    private SiliciumClient() {
    }
    //?}

    public static void init() {
        //? if >=1.21.11 {
        /*MemoryReturn.afterLoading(PolygonSharing::forget);
        *///?}
        MemoryReport.registerClientSections(ClientMemoryReport::summary, ClientMemoryReport::sections);
        NativeTrim.register("jemalloc", NativeMemoryStats::purge);
        ModelFeatures.init();
        ClientCompatModules.init();
        //? if neoforge {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> tick());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(command()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> loggedIn());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> loggedOut());
        //?} elif forge {
        /*MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                tick();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(command()));
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> loggedIn());
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> loggedOut());
        *///?}
    }

    private static boolean loadingIssuesLogged;

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        //? if neoforge {
        if (Benchmark.ENABLED && !loadingIssuesLogged && !net.neoforged.fml.ModLoader.getLoadingIssues().isEmpty()) {
            loadingIssuesLogged = true;
            for (net.neoforged.fml.ModLoadingIssue issue : net.neoforged.fml.ModLoader.getLoadingIssues()) {
                LOGGER.error("[Silicium] Benchmark: loading issue {} {} {}", issue.severity(), issue.translationKey(), issue.translationArgs(), issue.cause());
            }
        }
        //?}
        if (minecraft.level != null && ++worldTicks % 200 == 0) {
            HeapAdvisor.inWorld();
        }
        ModelFeatures.tick(minecraft);
        ClientMemoryReturn.tick(minecraft);
        SoundRelease.tick(minecraft);
        // Quick play goes straight into a world, without the title screen
        if (Game.overlay(minecraft) == null && (minecraft.level != null || Game.screen(minecraft) instanceof TitleScreen)) {
            ScanDataRelease.releaseOnce();
            ShapeSharing.end();
            LazyFieldExtension.logOnce();
            TranslationPacking.tick(minecraft);
            //? if <1.21.4 {
            IngredientRelease.start(() -> minecraft.level != null && Game.overlay(minecraft) == null);
            //?}
        }
        if (Benchmark.ENABLED && Benchmark.PLAY) {
            GameplayBenchmark.tick(minecraft, SiliciumClient::addClientFigures);
        } else if (Benchmark.ENABLED && Game.overlay(minecraft) == null && Game.screen(minecraft) instanceof TitleScreen) {
            Benchmark.start("client", SiliciumClient::addClientFigures, () -> minecraft.execute(() -> {
                if (Benchmark.SELFTEST) {
                    TextureSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    ModelFeatures.bakerySelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    ModelFeatures.quadSelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    ModelFeatures.registrySelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    SearchSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    TranslationSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    MixinDataRelease.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    NestedJars.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    StateCodecSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    ModelFeatures.assetSelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    try {
                        LOGGER.info("[Silicium] Self-test: memory report written to {}", MemoryReport.write(minecraft.getSingleplayerServer(), null));
                    } catch (Exception e) {
                        LOGGER.error("[Silicium] Self-test: memory report failed", e);
                    }
                }
                if (Benchmark.EXIT) {
                    minecraft.stop();
                }
            }));
        }
    }

    private static void addClientFigures(Map<String, Object> result) {
        ImageEviction.Stats sprites = ImageEviction.stats();
        SoundRelease.addBenchmarkFigures(result);
        AtlasTrim.addBenchmarkFigures(result);
        //? if >=1.21.11 {
        /*AnimationSheet.addBenchmarkFigures(result);
        PolygonSharing.addBenchmarkFigures(result);
        *///?}
        ClientCompatModules.addFigures(result);
        ModelFeatures.addFigures(result);
        TranslationSelfTest.addFigures(result);
        SharedRecipes.addFigures(result);
        result.put("searchTexts", TextIndex.texts());
        result.put("searchCharacters", TextIndex.characters());
        result.put("spritesReevicted", ImageEviction.reevicted());
        result.put("lwjglNativeBytes", NativeMemoryStats.lwjglAllocatedBytes());
        result.put("spriteRawBytes", SpriteCompression.atlases().values().stream()
                .mapToLong(SpriteCompression.AtlasStats::rawBytes).sum());
        result.put("spritesEvictedImages", sprites.evictedImages());
        result.put("spritesEvictedRawBytes", sprites.evictedRawBytes());
        result.put("spritesStoredBytes", sprites.storedBytes());
        result.put("spritesStoredMipmapBytes", SpriteCompression.storedMipmapBytes());
        result.put("spritesPendingFreeBytes", sprites.pendingFreeBytes());
        result.put("spritesRestoredImages", sprites.restoredImages());
        result.put("spritesKeptIncompressible", sprites.keptIncompressible());
        result.put("spritesKeptTouched", sprites.keptTouched());
        result.put("scanDataReleased", String.valueOf(ScanDataRelease.summary()));
        result.put("scanDataRescans", ScanDataRelease.rescans());
        result.put("reloadCallers", CallerSampler.summary());
        Minecraft minecraft = Minecraft.getInstance();
        result.putAll(minecraft.submit(() -> {
            Map<String, Object> figures = new LinkedHashMap<>();
            ClientProbes.addFigures(figures);
            return figures;
        }).join());
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            result.putAll(server.submit(() -> {
                Map<String, Object> figures = new LinkedHashMap<>();
                ServerLevel overworld = server.overworld();
                Probes.addLightFigures(figures, "server", overworld, overworld.getLightEngine());
                return figures;
            }).join());
        }
    }

    public static void loggedIn() {
        //? if lambdas {
        /*LambdaPatching.playing(true);
        *///?}
        PeakProbe.milestone("world-joined");
    }

    public static void loggedOut() {
        //? if lambdas {
        /*LambdaPatching.playing(false);
        *///?}
        SharedRecipes.forget();
        dev.denismasterherobrine.silicium.leak.WorldLeaks.onClientLeft();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return command(SiliciumCommand::output);
    }

    public static <S> LiteralArgumentBuilder<S> command(Function<S, SiliciumCommand.Output> output) {
        Minecraft minecraft = Minecraft.getInstance();
        return SiliciumCommand.<S>create(null, output, minecraft, minecraft::getSingleplayerServer, SiliciumClient::recipes)
                .then(LiteralArgumentBuilder.<S>literal("selftest").executes(ctx -> {
                    for (String line : TextureSelfTest.run()) {
                        output.apply(ctx.getSource()).success(Component.literal(line));
                    }
                    return 1;
                }));
    }

    private static RecipeManager recipes() {
        //? if <1.21.2 {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.getConnection() != null ? minecraft.getConnection().getRecipeManager() : null;
        //?} else {
        /*return null;
        *///?}
    }
}
