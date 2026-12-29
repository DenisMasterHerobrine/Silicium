package dev.denismasterherobrine.silicium.modules;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
//? if >=1.21.1 {
import dev.denismasterherobrine.silicium.compat.kubejs.KubeJsTagLookups;
import dev.denismasterherobrine.silicium.compat.kubejs.TinyServerCompat;
import dev.denismasterherobrine.silicium.core.Background;
import java.util.concurrent.TimeUnit;
//?}
//? if compat {
import dev.denismasterherobrine.silicium.compat.confluence.SharedBiomes;
import dev.denismasterherobrine.silicium.compat.ga2.TagBitSharing;
import dev.denismasterherobrine.silicium.compat.hammerlib.HammerLibScanIndex;
import dev.denismasterherobrine.silicium.compat.owo.OwoSelfTest;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
//?}

// The modules for other mods, as far as this Minecraft version and loader has them.
public final class CompatModules {
    private CompatModules() {
    }

    public static void init() {
        //? if compat {
        TagBitSharing.init();
        MemoryReturn.afterLoading(HammerLibScanIndex::afterLoading);
        //?}
    }

    public static void dataLoaded(MinecraftServer server) {
        //? if >=1.21.1 {
        Background.schedule(() -> {
            if (server.isRunning()) {
                server.execute(KubeJsTagLookups::release);
            }
        }, 30, TimeUnit.SECONDS);
        //?}
    }

    public static void worldClosed() {
        //? if compat {
        SharedBiomes.clear();
        //?}
    }

    public static List<String> selfTest() {
        //? if compat {
        return OwoSelfTest.run();
        //?} else {
        /*return List.of();
        *///?}
    }

    public static void addFigures(Map<String, Object> result) {
        //? if >=1.21.1 {
        result.put("kubejsServerPauses", TinyServerCompat.pauses());
        //?}
    }
}
