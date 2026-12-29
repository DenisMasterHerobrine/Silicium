package dev.denismasterherobrine.silicium;

import dev.denismasterherobrine.silicium.modules.CompatModules;
import net.minecraft.commands.CommandSourceStack;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.denismasterherobrine.silicium.platform.Platform;
import com.mojang.logging.LogUtils;
import dev.denismasterherobrine.silicium.client.SiliciumClient;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.HeapAdvisor;
import dev.denismasterherobrine.silicium.jvm.JarChecksums;
//? if lambdas {
/*import dev.denismasterherobrine.silicium.lambda.LambdaPatching;
*///?}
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
import dev.denismasterherobrine.silicium.share.TemplateSharing;
import dev.denismasterherobrine.silicium.share.ValueSharing;
import dev.denismasterherobrine.silicium.state.StateCodecSelfTest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
//? if fabric {
/*import net.fabricmc.api.ModInitializer;
*///?} elif forge {
/*import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
*///?} else {
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
//?}

//? if fabric {
/*public class Silicium implements ModInitializer {
*///?} else {
@Mod(Silicium.MODID)
public class Silicium {
//?}
    public static final String MODID = "silicium";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static int emptyTicks;

    //? if fabric {
    /*@Override
    public void onInitialize() {
        init();
    }
    *///?} elif forge {
    /*public Silicium() {
        init();
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(Silicium::loadComplete));
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent event) -> serverStarted(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> serverStopped(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener((OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) {
                dataReloaded(event.getPlayerList().getServer());
            }
        });
        if (Platform.client()) {
            SiliciumClient.init();
        } else {
            MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(serverCommand()));
            MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
                if (event.phase == TickEvent.Phase.END) {
                    serverTick(event.getServer());
                }
            });
        }
    }
    *///?} else {
    public Silicium(IEventBus modBus) {
        init();
        modBus.addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(Silicium::loadComplete));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> serverStarted(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> serverStopped(event.getServer()));
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) {
                dataReloaded(event.getPlayerList().getServer());
            }
        });
        if (Platform.client()) {
            SiliciumClient.init();
        } else {
            NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(serverCommand()));
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> serverTick(event.getServer()));
        }
    }
    //?}

    private static void init() {
        SiliciumBootstrap.start(false);
        CompatModules.init();
        if (Benchmark.ENABLED) {
            //? if <26.4 {
            SharedConstants.IS_RUNNING_IN_IDE = false;
            //?}
        }
        Benchmark.startLoadRecording();
        MemoryReturn.afterLoading(CodecNames::trim);
        MemoryReturn.afterLoading(StateIds::afterLoading);
        JarChecksums.init();
        Background.scheduleRepeating(() -> {
            BlockCacheSharing.forgetIfIdle();
            ValueSharing.forgetIfIdle();
            TemplateSharing.forgetIfIdle();
        }, 1, TimeUnit.MINUTES);
        WorldLeaks.start();
    }

    public static void loadComplete() {
        Background.execute(MixinDataRelease::release);
        NestedJars.sweepLater("mods loaded");
    }

    public static void serverTick(MinecraftServer server) {
        if (server.getPlayerCount() > 0) {
            emptyTicks = 0;
            if (server.getTickCount() % 200 == 0) {
                HeapAdvisor.inWorld();
            }
        } else if (++emptyTicks == 20 * 60) {
            MemoryReturn.idle("the server became empty");
        }
    }

    public static void serverStopped(MinecraftServer server) {
        //? if lambdas {
        /*LambdaPatching.playing(false);
        *///?}
        CompatModules.worldClosed();
        WorldLeaks.onServerStopped(server);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> serverCommand() {
        return SiliciumCommand.<CommandSourceStack>create(SiliciumCommand.gameMaster(), SiliciumCommand::output, Runnable::run, () -> null, () -> null);
    }

    public static void serverStarted(MinecraftServer server) {
        //? if lambdas {
        /*LambdaPatching.playing(true);
        *///?}
        CompatModules.dataLoaded(server);
        if (!Platform.client()) {
            dedicatedServerStarted(server);
        }
    }

    public static void dataReloaded(MinecraftServer server) {
        CompatModules.dataLoaded(server);
    }

    private static void dedicatedServerStarted(MinecraftServer server) {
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
                server.submit(CompatModules::selfTest).join().forEach(line -> LOGGER.info("[Silicium] Self-test: {}", line));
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
