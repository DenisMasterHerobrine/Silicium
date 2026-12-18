package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.asset.LazyAssets;
import dev.denismasterherobrine.silicium.atlas.AtlasTrim;
import dev.denismasterherobrine.silicium.compat.azurelib.AzureKeyframes;
import dev.denismasterherobrine.silicium.compat.eclipticseasons.EclipticModels;
import dev.denismasterherobrine.silicium.compat.fancymenu.FancyMenuResourceIndex;
import dev.denismasterherobrine.silicium.compat.modernfix.ModernFixModelSets;
import dev.denismasterherobrine.silicium.compat.modernfix.ModernFixStateModels;
import dev.denismasterherobrine.silicium.compat.fusion.FusionCompat;
import dev.denismasterherobrine.silicium.compat.geckolib.GeckoKeyframes;
import dev.denismasterherobrine.silicium.compat.tacz.TaczSounds;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.HeapAdvisor;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.jvm.MixinDataRelease;
import dev.denismasterherobrine.silicium.jvm.NativeTrim;
import dev.denismasterherobrine.silicium.lazy.LazyFieldExtension;
import dev.denismasterherobrine.silicium.model.CompactModelGroups;
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.PrunedAtlas;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import dev.denismasterherobrine.silicium.registry.ModelRegistrySelfTest;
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
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import dev.denismasterherobrine.silicium.core.Background;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SiliciumClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static int worldTicks;

    private SiliciumClient() {
    }

    public static void init(IEventBus modBus) {
        MemoryReport.registerClientSections(ClientMemoryReport::summary, ClientMemoryReport::sections);
        NativeTrim.register("jemalloc", NativeMemoryStats::purge);
        MemoryReturn.onIdle(ModelTrimmer::releaseRebuilt);
        MemoryReturn.onIdle(QuadCompression::repackRestored);
        MemoryReturn.afterLoading(() -> Background.schedule(QuadCompression::repackRestored, 2, TimeUnit.SECONDS));
        MemoryReturn.afterLoading(GeckoKeyframes::loadingFinished);
        MemoryReturn.afterLoading(AzureKeyframes::loadingFinished);
        MemoryReturn.afterLoading(EclipticModels::afterLoading);
        MemoryReturn.afterLoading(FancyMenuResourceIndex::release);
        MemoryReturn.afterLoading(ModernFixModelSets::afterLoading);
        MemoryReturn.afterLoading(ModernFixStateModels::afterLoading);
        MemoryReturn.afterLoading(() -> Minecraft.getInstance().execute(CompactModelGroups::afterLoading));
        MemoryReturn.onIdle(FancyMenuResourceIndex::release);
        NeoForge.EVENT_BUS.addListener(SiliciumClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(SiliciumClient::registerCommands);
        NeoForge.EVENT_BUS.addListener(SiliciumClient::onLoggingOut);
        if (PeakProbe.ENABLED) {
            NeoForge.EVENT_BUS.addListener(SiliciumClient::onLoggingIn);
        }
    }

    private static boolean loadingIssuesLogged;

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (Benchmark.ENABLED && !loadingIssuesLogged && net.neoforged.fml.ModLoader.hasErrors()) {
            loadingIssuesLogged = true;
            for (net.neoforged.fml.ModLoadingIssue issue : net.neoforged.fml.ModLoader.getLoadingIssues()) {
                LOGGER.error("[Silicium] Benchmark: loading issue {} {} {}", issue.severity(), issue.translationKey(), issue.translationArgs(), issue.cause());
            }
        }
        if (minecraft.level != null && ++worldTicks % 200 == 0) {
            HeapAdvisor.inWorld();
        }
        ModelTrimmer.tick(minecraft);
        if (minecraft.getOverlay() == null || MemoryGovernor.lowRamMode()) {
            QuadCompression.compressPending();
            FusionCompat.runPending();
        }
        ClientMemoryReturn.tick(minecraft);
        SoundRelease.tick(minecraft);
        if (minecraft.getOverlay() == null && minecraft.screen instanceof TitleScreen) {
            ScanDataRelease.releaseOnce();
            ShapeSharing.end();
            LazyFieldExtension.logOnce();
            IngredientRelease.start(() -> minecraft.level != null && minecraft.getOverlay() == null);
        }
        if (Benchmark.ENABLED && Benchmark.PLAY) {
            GameplayBenchmark.tick(minecraft, SiliciumClient::addClientFigures);
        } else if (Benchmark.ENABLED && minecraft.getOverlay() == null && minecraft.screen instanceof TitleScreen) {
            Benchmark.start("client", SiliciumClient::addClientFigures, () -> minecraft.execute(() -> {
                if (Benchmark.SELFTEST) {
                    TextureSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    QuadCompression.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    ModelRegistrySelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    MixinDataRelease.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    NestedJars.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    StateCodecSelfTest.run().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                    assetSelfTest(minecraft).forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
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

    private static java.util.List<String> assetSelfTest(Minecraft minecraft) {
        net.minecraft.client.renderer.texture.TextureAtlas atlas =
                minecraft.getModelManager().getAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
        return AssetPruning.selfTest((Object) atlas instanceof PrunedAtlas.Host host ? host.silicium$pruned() : null, atlas);
    }

    private static void addClientFigures(Map<String, Object> result) {
        ImageEviction.Stats sprites = ImageEviction.stats();
        AssetPruning.addBenchmarkFigures(result);
        SoundRelease.addBenchmarkFigures(result);
        AtlasTrim.addBenchmarkFigures(result);
        LazyAssets.addBenchmarkFigures(result);
        result.put("spritesReevicted", ImageEviction.reevicted());
        result.put("lwjglNativeBytes", NativeMemoryStats.lwjglAllocatedBytes());
        result.put("spriteRawBytes", SpriteCompression.atlases().values().stream()
                .mapToLong(SpriteCompression.AtlasStats::rawBytes).sum());
        result.put("spritesEvictedImages", sprites.evictedImages());
        result.put("spritesEvictedRawBytes", sprites.evictedRawBytes());
        result.put("spritesStoredBytes", sprites.storedBytes());
        result.put("spritesPendingFreeBytes", sprites.pendingFreeBytes());
        result.put("spritesRestoredImages", sprites.restoredImages());
        result.put("spritesKeptIncompressible", sprites.keptIncompressible());
        result.put("spritesKeptTouched", sprites.keptTouched());
        ModelTrimmer.Result models = ModelTrimmer.lastResult();
        result.put("modelsReleasedFiles", models != null ? models.modelResources() : 0);
        result.put("modelsReleasedUnbaked", models != null ? models.unbakedModels() : 0);
        result.put("modelsReleasedBakeCache", models != null ? models.bakedCacheEntries() : 0);
        result.put("modelsReleasedTopLevel", models != null ? models.topLevelModels() : 0);
        result.put("modelsReleasedBlockStateFiles", models != null ? models.blockStateFiles() : 0);
        result.put("modelsLazyReloads", ModelTrimmer.lazyReloads());
        result.put("modelsRebuiltReleased", ModelTrimmer.rebuiltReleased());
        result.put("taczSoundsDecoded", TaczSounds.decodedSounds());
        result.put("taczSoundBuffers", TaczSounds.buffers());
        result.put("geckolibConstantsShared", GeckoKeyframes.shared());
        result.put("azurelibValuesShared", AzureKeyframes.shared());
        result.put("quadsAdded", QuadDeduplicator.lastLookups());
        result.put("quadsUnique", QuadDeduplicator.lastUnique());
        result.put("quadsShared", QuadDeduplicator.lastShared());
        QuadCompression.addFigures(result);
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

    private static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        PeakProbe.milestone("world-joined");
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        dev.denismasterherobrine.silicium.leak.WorldLeaks.onClientLeft();
    }

    private static void registerCommands(RegisterClientCommandsEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        event.getDispatcher().register(SiliciumCommand.create(0, minecraft,
                        minecraft::getSingleplayerServer,
                        () -> minecraft.getConnection() != null ? minecraft.getConnection().getRecipeManager() : null)
                .then(Commands.literal("selftest").executes(ctx -> {
                    for (String line : TextureSelfTest.run()) {
                        ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                    }
                    return 1;
                })));
    }
}
