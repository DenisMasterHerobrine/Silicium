package dev.denismasterherobrine.silicium.compat.geckolib;

import dev.denismasterherobrine.silicium.asset.LazyAssetMap;
import dev.denismasterherobrine.silicium.asset.LazyAssets;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GeckoAssets {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String CACHE = "software.bernie.geckolib.cache.GeckoLibCache";
    static final String ANIMATIONS = "geckolib:animations";
    static final String MODELS = "geckolib:geo";

    private static volatile boolean probing;
    private static volatile boolean animationsHooked;
    private static volatile boolean modelsHooked;
    private static volatile boolean logged;

    private GeckoAssets() {
    }

    public static CompletableFuture<Void> load(Executor executor, ResourceManager resources, String directory,
                                               Function<ResourceLocation, ?> loader, Set<String> excluded) {
        String name = directory.equals("animations") ? ANIMATIONS : directory.equals("geo") ? MODELS : null;
        if (name == null || !FeatureManager.isEnabled(Feature.GECKOLIB_ASSETS) || !hooked()) {
            return null;
        }
        return LazyAssets.list(name, executor, resources, directory, excluded, loader);
    }

    private static boolean hooked() {
        if (!animationsHooked || !modelsHooked) {
            probing = true;
            try {
                Class<?> cache = Class.forName(CACHE, false, GeckoAssets.class.getClassLoader());
                cache.getMethod("getBakedAnimations").invoke(null);
                cache.getMethod("getBakedModels").invoke(null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // Not hooked: GeckoLib loads as before
            } finally {
                probing = false;
            }
            if (!logged && (!animationsHooked || !modelsHooked)) {
                logged = true;
                LOGGER.info("[Silicium] GeckoLib's model and animation lists stay as they are: its getters did not take Silicium's change");
            }
        }
        return animationsHooked && modelsHooked;
    }

    public static Map<?, ?> animations(Map<?, ?> original) {
        if (probing) {
            animationsHooked = true;
            return original;
        }
        LazyAssetMap<?> lazy = LazyAssets.map(ANIMATIONS);
        return lazy != null ? lazy : original;
    }

    public static Map<?, ?> models(Map<?, ?> original) {
        if (probing) {
            modelsHooked = true;
            return original;
        }
        LazyAssetMap<?> lazy = LazyAssets.map(MODELS);
        return lazy != null ? lazy : original;
    }
}
