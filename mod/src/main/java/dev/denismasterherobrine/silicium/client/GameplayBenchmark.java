package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import dev.denismasterherobrine.silicium.language.TranslationSelfTest;
import dev.denismasterherobrine.silicium.search.SearchSelfTest;
import dev.denismasterherobrine.silicium.modules.CompatModules;
import dev.denismasterherobrine.silicium.modules.ClientCompatModules;
import dev.denismasterherobrine.silicium.cache.StructureRelease;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.sound.SoundRelease;
import dev.denismasterherobrine.silicium.structure.StructureUpgradeCache;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.server.IntegratedServer;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.jvm.MixinDataRelease;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.report.AllocationReport;
import dev.denismasterherobrine.silicium.report.Benchmark;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
//? if <26.1 {
import net.minecraft.world.level.GameRules;
//?}
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import dev.denismasterherobrine.silicium.platform.Platform;
import dev.denismasterherobrine.silicium.stateid.CompactModelGroups;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class GameplayBenchmark {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static volatile boolean started;
    private static int messageTicks;

    private GameplayBenchmark() {
    }

    static void tick(Minecraft minecraft, Consumer<Map<String, Object>> extra) {
        boolean inWorld = minecraft.level != null && minecraft.player != null; // quick play
        if (started || Game.overlay(minecraft) != null) {
            return;
        }
        Screen screen = Game.screen(minecraft);
        if (!inWorld && !(screen instanceof TitleScreen)) {
            // A mod's first-start message
            if (screen != null && !screen.getClass().getName().startsWith("net.minecraft.") && ++messageTicks == 100) {
                messageTicks = 0;
                LOGGER.info("[Silicium] Benchmark: closing {}", screen.getClass().getName());
                Game.show(minecraft, new TitleScreen());
            }
            return;
        }
        started = true;
        Benchmark.markLoaded();
        Thread thread = new Thread(() -> run(minecraft, extra), "Silicium Gameplay Benchmark");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(Minecraft minecraft, Consumer<Map<String, Object>> extra) {
        try {
            sleep(Benchmark.settleSeconds());
            if (minecraft.level == null) {
                Benchmark.measure("", "client", extra);
                selfTest(minecraft, "title screen");

                String existing = System.getProperty("silicium.benchmark.world");
                String server = System.getProperty("silicium.benchmark.server");
                if (server != null) {
                    minecraft.submit(() -> join(minecraft, server)).get();
                } else if (existing != null) {
                    minecraft.submit(() -> openWorld(minecraft, existing)).get();
                } else {
                    deleteOldWorlds(Platform.gameDir().resolve("saves"));
                    String world = "silicium-bench-" + System.currentTimeMillis();
                    minecraft.submit(() -> createWorld(minecraft, world)).get();
                }
                waitUntil(() -> minecraft.level != null && minecraft.player != null, 300);
            }
            LOGGER.info("[Silicium] Benchmark: joined the world, letting chunks load");
            sleep(5);
            jdk.jfr.Recording recording = Benchmark.JFR ? AllocationReport.start() : null;
            sleep(Integer.getInteger("silicium.benchmark.worldSeconds", 35));
            Map<String, Object> rates = new HashMap<>();
            if (recording != null) {
                rates.put("ingameAllocMBps", AllocationReport.stop(recording, Benchmark.label("ingame", "client")).megabytesPerSecond());
            }
            Benchmark.measure("ingame", "client", extra, rates);
            MemoryReturn.idle("the game was paused (benchmark)");
            sleep(10);
            Benchmark.measure("paused", "client", extra);
            if (Benchmark.RELOAD) {
                exerciseAndReload(minecraft, extra);
            } else {
                selfTest(minecraft, "in game");
            }
            minecraft.submit(() -> leave(minecraft)).get();
            waitUntil(() -> minecraft.level == null && Game.screen(minecraft) instanceof TitleScreen, 120);
            sleep(5);
            selfTest(minecraft, "after leaving");
        } catch (Throwable t) {
            LOGGER.error("[Silicium] Gameplay benchmark failed", t);
        }
        if (Benchmark.EXIT) {
            minecraft.execute(minecraft::stop);
        }
    }

    private static void exerciseAndReload(Minecraft minecraft, Consumer<Map<String, Object>> extra) throws Exception {
        String exercised = minecraft.submit(() -> ModelFeatures.exercise(minecraft)).get();
        LOGGER.info("[Silicium] Benchmark: {}", exercised);
        selfTest(minecraft, "in game");

        LOGGER.info("[Silicium] Benchmark: reloading resources");
        Object before = ModelFeatures.lastTrim();
        CompletableFuture<Void> reload = minecraft.submit(minecraft::reloadResourcePacks).get();
        reload.get(10, TimeUnit.MINUTES);
        boolean trims = FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM);
        waitUntil(() -> Game.overlay(minecraft) == null && (!trims || ModelFeatures.lastTrim() != before), 120);
        sleep(Benchmark.settleSeconds());
        Benchmark.measure("reloaded", "client", extra);
        String exercisedAgain = minecraft.submit(() -> ModelFeatures.exercise(minecraft)).get();
        LOGGER.info("[Silicium] Benchmark after reload: {}", exercisedAgain);
        selfTest(minecraft, "after reload");
    }

    private static void selfTest(Minecraft minecraft, String when) throws Exception {
        if (!Benchmark.SELFTEST) {
            return;
        }
        List<String> lines = minecraft.submit(TextureSelfTest::run).get();
        lines.forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        ModelFeatures.bakerySelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        ModelFeatures.quadSelfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        minecraft.submit(ModelFeatures::registrySelfTest).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        minecraft.submit(() -> CompactModelGroups.selfTest()).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        SearchSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        TranslationSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        MixinDataRelease.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        NestedJars.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        minecraft.submit(CompatModules::selfTest).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            SharedRecipes.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
            //? if <1.21.4 {
            server.submit(() -> IngredientRelease.selfTest(server.getRecipeManager())).get()
                    .forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
            //?}
            StructureUpgradeCache.selfTest(server).forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
            //? if <26.3 {
            LOGGER.info("[Silicium] Self-test ({}): {}", when, server.submit(() -> StructureRelease.selfTest(server.getStructureManager())).get());
            //?}
        }
        minecraft.submit(ModelFeatures::assetSelfTest).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        if (minecraft.player != null) {
            minecraft.submit(ClientCompatModules::assetSelfTest).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        }
        if (minecraft.player != null && FeatureManager.isEnabled(Feature.SOUND_RELEASE)) {
            minecraft.submit(() -> SoundRelease.testPlay(minecraft)).get();
            sleep(2);
            LOGGER.info("[Silicium] Self-test ({}): {}", when, minecraft.submit(SoundRelease::testRelease).get());
            LOGGER.info("[Silicium] Self-test ({}): {}", when, minecraft.submit(SoundRelease::testReport).get());
        }
        if (minecraft.player != null) {
            String sample = minecraft.submit(() -> ClientCompatModules.playSample(minecraft)).get();
            if (sample != null) {
                LOGGER.info("[Silicium] Self-test ({}): {}", when, sample);
                sleep(3);
                LOGGER.info("[Silicium] Self-test ({}): {}", when, ClientCompatModules.sampleReport());
            }
        }
    }

    private static void join(Minecraft minecraft, String address) {
        //? if >=1.20.5 {
        ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(address),
                new ServerData("test", address, ServerData.Type.OTHER), false, null);
        //?} else {
        /*ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(address), new ServerData("test", address, false), false);
        *///?}
    }

    private static void leave(Minecraft minecraft) {
        //? if >=1.21.9 {
        /*minecraft.disconnectFromWorld(net.minecraft.network.chat.Component.empty());
        *///?} else {
        minecraft.level.disconnect();
        //? if >=1.20.5 {
        minecraft.disconnect();
        //?} else {
        /*minecraft.clearLevel();
        *///?}
        //?}
        Game.show(minecraft, new TitleScreen());
    }

    private static void openWorld(Minecraft minecraft, String name) {
        //? if >=1.20.5 {
        minecraft.createWorldOpenFlows().openWorld(name, () -> LOGGER.error("[Silicium] Benchmark: could not open {}", name));
        //?} else {
        /*minecraft.createWorldOpenFlows().loadLevel(Game.screen(minecraft), name);
        *///?}
    }

    private static void createWorld(Minecraft minecraft, String name) {
        WorldDataConfiguration data = WorldDataConfiguration.DEFAULT;
        //? if >=26.1 {
        /*LevelSettings settings = new LevelSettings(name, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, data);
        *///?} elif >=1.21.2 {
        /*LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(data.enabledFeatures()), data);
        *///?} else {
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), data);
        //?}
        WorldOptions options = new WorldOptions(20261006L, true, false);
        //? if >=1.20.5 {
        minecraft.createWorldOpenFlows().createFreshLevel(name, settings, options, WorldPresets::createNormalWorldDimensions, Game.screen(minecraft));
        //?} else {
        /*minecraft.createWorldOpenFlows().createFreshLevel(name, settings, options, WorldPresets::createNormalWorldDimensions);
        *///?}
    }

    private static void deleteOldWorlds(Path saves) throws IOException {
        if (!Files.isDirectory(saves)) {
            return;
        }
        try (Stream<Path> worlds = Files.list(saves)) {
            for (Path world : worlds.filter(p -> p.getFileName().toString().startsWith("silicium-bench-")).toList()) {
                try (Stream<Path> files = Files.walk(world)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(file);
                    }
                }
            }
        }
    }

    private static void waitUntil(BooleanSupplier condition, int timeoutSeconds) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("Timed out waiting for the game");
            }
            Thread.sleep(250L);
        }
    }

    private static void sleep(int seconds) throws InterruptedException {
        Thread.sleep(seconds * 1000L);
    }
}
