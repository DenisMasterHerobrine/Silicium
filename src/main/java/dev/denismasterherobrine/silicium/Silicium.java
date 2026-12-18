package dev.denismasterherobrine.silicium;

import dev.denismasterherobrine.silicium.compat.ga2.TagBitSharing;
import com.mojang.logging.LogUtils;
import dev.denismasterherobrine.silicium.client.SiliciumClient;
import dev.denismasterherobrine.silicium.compat.confluence.SharedBiomes;
import dev.denismasterherobrine.silicium.compat.hammerlib.HammerLibScanIndex;
import dev.denismasterherobrine.silicium.compat.kubejs.KubeJsTagLookups;
import dev.denismasterherobrine.silicium.compat.owo.OwoSelfTest;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.HeapAdvisor;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.jvm.MixinDataRelease;
import dev.denismasterherobrine.silicium.lazy.LazyFieldExtension;
import dev.denismasterherobrine.silicium.leak.CodecNames;
import dev.denismasterherobrine.silicium.leak.WorldLeaks;
import dev.denismasterherobrine.silicium.stateid.StateIds;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.report.Benchmark;
import dev.denismasterherobrine.silicium.report.MemoryReport;
import dev.denismasterherobrine.silicium.report.Probes;
import dev.denismasterherobrine.silicium.report.SiliciumCommand;
import dev.denismasterherobrine.silicium.scandata.ScanDataRelease;
import dev.denismasterherobrine.silicium.shape.ShapeSharing;
import dev.denismasterherobrine.silicium.share.BlockCacheSharing;
import dev.denismasterherobrine.silicium.share.ValueSharing;
import dev.denismasterherobrine.silicium.state.StateCodecSelfTest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(Silicium.MODID)
public class Silicium {
    public static final String MODID = "silicium";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static int emptyTicks;

    public Silicium(IEventBus modBus, Dist dist) {
        SiliciumBootstrap.start(false);
        TagBitSharing.init();
        if (Benchmark.ENABLED) {
            SharedConstants.IS_RUNNING_IN_IDE = false;
        }
        Benchmark.startLoadRecording();
        modBus.addListener(Silicium::onLoadComplete);
        MemoryReturn.afterLoading(CodecNames::trim);
        MemoryReturn.afterLoading(HammerLibScanIndex::afterLoading);
        MemoryReturn.afterLoading(StateIds::afterLoading);
        Background.scheduleRepeating(() -> {
            BlockCacheSharing.forgetIfIdle();
            ValueSharing.forgetIfIdle();
        }, 1, TimeUnit.MINUTES);
        WorldLeaks.start();
        NeoForge.EVENT_BUS.addListener(Silicium::afterServerData);
        NeoForge.EVENT_BUS.addListener(Silicium::afterDataReload);
        NeoForge.EVENT_BUS.addListener(Silicium::onServerStopped);

        if (dist.isClient()) {
            SiliciumClient.init(modBus);
        } else {
            NeoForge.EVENT_BUS.addListener(Silicium::registerServerCommands);
            NeoForge.EVENT_BUS.addListener(Silicium::onServerStarted);
            NeoForge.EVENT_BUS.addListener(Silicium::onServerTick);
        }
    }

    private static void onLoadComplete(FMLLoadCompleteEvent event) {
        event.enqueueWork(() -> Background.execute(MixinDataRelease::release));
        NestedJars.sweepLater("mods loaded");
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getPlayerCount() > 0) {
            emptyTicks = 0;
            if (event.getServer().getTickCount() % 200 == 0) {
                HeapAdvisor.inWorld();
            }
        } else if (++emptyTicks == 20 * 60) {
            MemoryReturn.idle("the server became empty");
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        SharedBiomes.clear();
        WorldLeaks.onServerStopped(event.getServer());
    }

    private static void registerServerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(SiliciumCommand.create(2, Runnable::run, () -> null, () -> null));
    }

    private static void afterServerData(ServerStartedEvent event) {
        releaseDataLoadState(event.getServer());
    }

    private static void afterDataReload(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            releaseDataLoadState(event.getPlayerList().getServer());
        }
    }

    private static void releaseDataLoadState(MinecraftServer server) {
        Background.schedule(() -> {
            if (server.isRunning()) {
                server.execute(KubeJsTagLookups::release);
            }
        }, 30, TimeUnit.SECONDS);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ScanDataRelease.releaseOnce();
        ShapeSharing.end();
        LazyFieldExtension.logOnce();
        IngredientRelease.start(server::isRunning);
        MemoryReturn.loadingFinished("server start-up");
        Benchmark.start("server", result -> result.putAll(server.submit(() -> {
            Map<String, Object> figures = new LinkedHashMap<>();
            ServerLevel overworld = server.overworld();
            Probes.addLightFigures(figures, "server", overworld, overworld.getLightEngine());
            return figures;
        }).join()), () -> {
            if (Benchmark.SELFTEST) {
                server.submit(StateCodecSelfTest::run).join().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                MixinDataRelease.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                NestedJars.selfTest().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                server.submit(OwoSelfTest::run).join().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
                try {
                    LOGGER.info("[Silicium] Self-test: memory report written to {}", MemoryReport.write(server, null));
                } catch (Exception e) {
                    LOGGER.error("[Silicium] Self-test: memory report failed", e);
                }
            }
            if (Benchmark.EXIT) {
                server.execute(() -> server.halt(false));
            }
        });
        LOGGER.debug("[Silicium] Server started");
    }
}
