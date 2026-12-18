package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.compat.owo.OwoSelfTest;
import dev.denismasterherobrine.silicium.asset.LazyAssets;
import dev.denismasterherobrine.silicium.cache.StructureRelease;
import dev.denismasterherobrine.silicium.compat.tacz.TaczSounds;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.sound.SoundRelease;
import dev.denismasterherobrine.silicium.structure.StructureUpgradeCache;
import net.minecraft.client.server.IntegratedServer;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.jvm.MixinDataRelease;
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.registry.ModelRegistrySelfTest;
import dev.denismasterherobrine.silicium.report.AllocationReport;
import dev.denismasterherobrine.silicium.report.Benchmark;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class GameplayBenchmark {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static volatile boolean started;

    private GameplayBenchmark() {
    }

    static void tick(Minecraft minecraft, Consumer<Map<String, Object>> extra) {
        if (started || minecraft.getOverlay() != null || !(minecraft.screen instanceof TitleScreen)) {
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
            Benchmark.measure("", "client", extra);
            selfTest(minecraft, "title screen");

            Path saves = FMLPaths.GAMEDIR.get().resolve("saves");
            deleteOldWorlds(saves);
            String world = "silicium-bench-" + System.currentTimeMillis();
            minecraft.submit(() -> createWorld(minecraft, world)).get();
            waitUntil(() -> minecraft.level != null && minecraft.player != null, 300);
            LOGGER.info("[Silicium] Benchmark: joined the world, letting chunks load");
            sleep(5);
            jdk.jfr.Recording recording = Benchmark.JFR ? AllocationReport.start() : null;
            sleep(35);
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
        } catch (Throwable t) {
            LOGGER.error("[Silicium] Gameplay benchmark failed", t);
        }
        if (Benchmark.EXIT) {
            minecraft.execute(minecraft::stop);
        }
    }

    private static void exerciseAndReload(Minecraft minecraft, Consumer<Map<String, Object>> extra) throws Exception {
        String exercised = minecraft.submit(() -> exerciseModels(minecraft)).get();
        LOGGER.info("[Silicium] Benchmark: {}", exercised);
        selfTest(minecraft, "in game");

        LOGGER.info("[Silicium] Benchmark: reloading resources");
        ModelTrimmer.Result before = ModelTrimmer.lastResult();
        CompletableFuture<Void> reload = minecraft.submit(minecraft::reloadResourcePacks).get();
        reload.get(10, TimeUnit.MINUTES);
        boolean trims = FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM);
        waitUntil(() -> minecraft.getOverlay() == null && (!trims || ModelTrimmer.lastResult() != before), 120);
        sleep(Benchmark.settleSeconds());
        Benchmark.measure("reloaded", "client", extra);
        String exercisedAgain = minecraft.submit(() -> exerciseModels(minecraft)).get();
        LOGGER.info("[Silicium] Benchmark after reload: {}", exercisedAgain);
        selfTest(minecraft, "after reload");
    }

    private static void selfTest(Minecraft minecraft, String when) throws Exception {
        if (!Benchmark.SELFTEST) {
            return;
        }
        List<String> lines = minecraft.submit(TextureSelfTest::run).get();
        lines.forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        QuadCompression.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        minecraft.submit(ModelRegistrySelfTest::run).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        MixinDataRelease.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        NestedJars.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        minecraft.submit(OwoSelfTest::run).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            server.submit(() -> IngredientRelease.selfTest(server.getRecipeManager())).get()
                    .forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
            StructureUpgradeCache.selfTest(server).forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
            LOGGER.info("[Silicium] Self-test ({}): {}", when, server.submit(() -> StructureRelease.selfTest(server.getStructureManager())).get());
        }
        if (minecraft.player != null) {
            minecraft.submit(LazyAssets::selfTest).get().forEach(line -> LOGGER.info("[Silicium] Self-test ({}): {}", when, line));
        }
        if (minecraft.player != null && FeatureManager.isEnabled(Feature.SOUND_RELEASE)) {
            minecraft.submit(() -> SoundRelease.testPlay(minecraft)).get();
            sleep(2);
            LOGGER.info("[Silicium] Self-test ({}): {}", when, minecraft.submit(SoundRelease::testRelease).get());
            LOGGER.info("[Silicium] Self-test ({}): {}", when, minecraft.submit(SoundRelease::testReport).get());
        }
        if (minecraft.player != null) {
            LOGGER.info("[Silicium] Self-test ({}): {}", when, minecraft.submit(() -> TaczSounds.playSample(minecraft.player)).get());
            sleep(3);
            LOGGER.info("[Silicium] Self-test ({}): {}", when, TaczSounds.sampleReport());
        }
    }

    private static void createWorld(Minecraft minecraft, String name) {
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                WorldDataConfiguration.DEFAULT);
        minecraft.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261006L, true, false),
                WorldPresets::createNormalWorldDimensions, minecraft.screen);
    }

    private static String exerciseModels(Minecraft minecraft) {
        RandomSource random = RandomSource.create(1);
        int items = 0;
        int states = 0;
        long quads = 0;
        int failures = 0;
        int tooltips = 0;
        int tooltipFailures = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            try {
                new ItemStack(item).getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.Default.NORMAL);
                tooltips++;
            } catch (Throwable t) {
                if (++tooltipFailures <= 3) {
                    LOGGER.warn("[Silicium] Benchmark: tooltip of item {} failed", BuiltInRegistries.ITEM.getKey(item), t);
                }
            }
            try {
                BakedModel model = minecraft.getItemRenderer().getModel(new ItemStack(item), minecraft.level, minecraft.player, 0);
                for (Direction side : SIDES) {
                    random.setSeed(1);
                    quads += model.getQuads(null, side, random).size();
                }
                items++;
            } catch (Throwable t) {
                if (++failures <= 5) {
                    LOGGER.warn("[Silicium] Benchmark: model of item {} failed", BuiltInRegistries.ITEM.getKey(item), t);
                }
            }
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                try {
                    BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
                    for (Direction side : SIDES) {
                        random.setSeed(1);
                        List<BakedQuad> list = model.getQuads(state, side, random, ModelData.EMPTY, null);
                        quads += list.size();
                    }
                    states++;
                } catch (Throwable t) {
                    if (++failures <= 5) {
                        LOGGER.warn("[Silicium] Benchmark: model of {} failed", state, t);
                    }
                }
            }
        }
        return String.format(Locale.ROOT, "resolved %d item models and %d block state models (%d quads), %d failures, %d files reloaded on demand so far; "
                        + "built %d item tooltips, %d failures",
                items, states, quads, failures, ModelTrimmer.lazyReloads(), tooltips, tooltipFailures);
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
