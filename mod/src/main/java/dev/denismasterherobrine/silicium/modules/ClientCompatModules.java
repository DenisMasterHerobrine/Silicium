package dev.denismasterherobrine.silicium.modules;

import dev.denismasterherobrine.silicium.compat.fancymenu.FancyMenuResourceIndex;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
//? if compat {
import dev.denismasterherobrine.silicium.asset.LazyAssets;
import dev.denismasterherobrine.silicium.compat.azurelib.AzureKeyframes;
import dev.denismasterherobrine.silicium.compat.eclipticseasons.EclipticModels;
import dev.denismasterherobrine.silicium.compat.fusion.FusionCompat;
import dev.denismasterherobrine.silicium.compat.geckolib.GeckoKeyframes;
import dev.denismasterherobrine.silicium.compat.modernfix.ModernFixModelSets;
import dev.denismasterherobrine.silicium.compat.modernfix.ModernFixStateModels;
import dev.denismasterherobrine.silicium.compat.tacz.TaczFiles;
import dev.denismasterherobrine.silicium.compat.tacz.TaczSounds;
//?}

// The client part of the modules for other mods, as far as this Minecraft version and loader has them.
public final class ClientCompatModules {
    private ClientCompatModules() {
    }

    public static void init() {
        MemoryReturn.afterLoading(FancyMenuResourceIndex::release);
        MemoryReturn.onIdle(FancyMenuResourceIndex::release);
        //? if compat {
        MemoryReturn.afterLoading(GeckoKeyframes::loadingFinished);
        MemoryReturn.afterLoading(AzureKeyframes::loadingFinished);
        MemoryReturn.afterLoading(EclipticModels::afterLoading);
        MemoryReturn.afterLoading(ModernFixModelSets::afterLoading);
        MemoryReturn.afterLoading(ModernFixStateModels::afterLoading);
        //?}
    }

    public static void tick() {
        //? if compat {
        TaczFiles.tick();
        //?}
    }

    public static void quadsReady() {
        //? if compat {
        FusionCompat.runPending();
        //?}
    }

    public static void worldLeft() {
        CompatModules.worldClosed();
        //? if compat {
        TaczFiles.worldLeft();
        //?}
    }

    public static String summary() {
        //? if compat {
        return FusionCompat.lastSummary() != null ? "Fusion models: " + FusionCompat.lastSummary() : null;
        //?} else {
        /*return null;
        *///?}
    }

    public static List<String> assetSelfTest() {
        //? if compat {
        return LazyAssets.selfTest();
        //?} else {
        /*return List.of();
        *///?}
    }

    public static String playSample(Minecraft minecraft) {
        //? if compat {
        return TaczSounds.playSample(minecraft.player);
        //?} else {
        /*return null;
        *///?}
    }

    public static String sampleReport() {
        //? if compat {
        return TaczSounds.sampleReport();
        //?} else {
        /*return null;
        *///?}
    }

    public static void addFigures(Map<String, Object> result) {
        //? if compat {
        LazyAssets.addBenchmarkFigures(result);
        result.put("taczSoundsDecoded", TaczSounds.decodedSounds());
        result.put("taczSoundBuffers", TaczSounds.buffers());
        result.put("geckolibConstantsShared", GeckoKeyframes.shared());
        result.put("azurelibValuesShared", AzureKeyframes.shared());
        //?}
    }
}
