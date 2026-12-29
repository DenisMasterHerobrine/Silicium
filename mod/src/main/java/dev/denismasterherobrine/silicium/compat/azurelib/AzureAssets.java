package dev.denismasterherobrine.silicium.compat.azurelib;

import dev.denismasterherobrine.silicium.asset.LazyAssetMap;
import dev.denismasterherobrine.silicium.asset.LazyAssets;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AzureAssets {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String LEGACY = "mod.azure.azurelib.common.internal.common.cache.AzureLibCache";
    private static final String ANIMATION_CACHE = ".animation.cache.AzBakedAnimationCache";
    private static final String MODEL_CACHE = ".model.cache.AzBakedModelCache";
    static final String ANIMATIONS = "azurelib:animations";
    static final String MODELS = "azurelib:geo";
    private static final ResourceLocation PROBE = ResourceLocation.fromNamespaceAndPath("silicium", "probe");

    private static final ClassValue<String> NAMES = new ClassValue<>() {
        @Override
        protected String computeValue(Class<?> type) {
            String name = type.getName();
            String root = AzureKeyframes.root(name.replace('.', '/'));
            if (root == null) {
                return null;
            }
            String copy = root.substring(root.lastIndexOf('/') + 1);
            return name.endsWith(ANIMATION_CACHE) ? copy + ":az_animations" : name.endsWith(MODEL_CACHE) ? copy + ":az_geo" : null;
        }
    };

    private static volatile boolean probing;
    private static volatile boolean animationsHooked;
    private static volatile boolean modelsHooked;
    private static final Set<String> HOOKED = ConcurrentHashMap.newKeySet();
    private static volatile boolean logged;

    private AzureAssets() {
    }

    public static CompletableFuture<Void> loadLegacy(Executor executor, ResourceManager resources, String directory,
                                                     Function<ResourceLocation, ?> loader) {
        String name = directory.equals("animations") ? ANIMATIONS : directory.equals("geo") ? MODELS : null;
        if (name == null || !FeatureManager.isEnabled(Feature.AZURELIB_ASSETS) || !legacyHooked()) {
            return null;
        }
        return LazyAssets.list(name, executor, resources, directory, excluded(), loader);
    }

    public static CompletableFuture<Void> loadRewrite(Object cache, Executor executor, ResourceManager resources, String directory,
                                                      Function<ResourceLocation, ?> loader, Set<String> excluded) {
        String name = listName(cache, directory);
        if (name == null || !FeatureManager.isEnabled(Feature.AZURELIB_ASSETS) || !rewriteHooked(cache, name)) {
            return null;
        }
        return LazyAssets.list(name, executor, resources, directory, excluded, loader);
    }

    // Since 3.1.19 the caches keep the map they get here and only look entries up in it.
    @SuppressWarnings("unchecked")
    public static CompletableFuture<Map<ResourceLocation, Object>> loadMap(Object cache, Executor executor, ResourceManager resources, String directory,
                                                                           Function<ResourceLocation, ?> loader, Set<String> excluded) {
        String name = listName(cache, directory);
        if (name == null || !FeatureManager.isEnabled(Feature.AZURELIB_ASSETS)) {
            return null;
        }
        return LazyAssets.listMap(name, executor, resources, directory, excluded, (Function<ResourceLocation, Object>) loader);
    }

    private static String listName(Object cache, String directory) {
        String name = NAMES.get(cache.getClass());
        return name != null && directory.equals(name.endsWith(":az_animations") ? "animations" : "geo") ? name : null;
    }

    private static boolean legacyHooked() {
        if (!animationsHooked || !modelsHooked) {
            probing = true;
            try {
                Class<?> cache = Class.forName(LEGACY, false, AzureAssets.class.getClassLoader());
                cache.getMethod("getBakedAnimations").invoke(null);
                cache.getMethod("getBakedModels").invoke(null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // Not hooked (or AzureLib not initialized yet): it loads as before
            } finally {
                probing = false;
            }
            notHooked(animationsHooked && modelsHooked);
        }
        return animationsHooked && modelsHooked;
    }

    private static boolean rewriteHooked(Object cache, String name) {
        if (!HOOKED.contains(name)) {
            probing = true;
            try {
                cache.getClass().getMethod("getNullable", ResourceLocation.class).invoke(cache, PROBE);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // Not hooked: AzureLib loads as before
            } finally {
                probing = false;
            }
            notHooked(HOOKED.contains(name));
        }
        return HOOKED.contains(name);
    }

    private static void notHooked(boolean hooked) {
        if (!hooked && !logged) {
            logged = true;
            LOGGER.info("[Silicium] Some of AzureLib's model and animation lists stay as they are: their getters did not take Silicium's change");
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<String> excluded() {
        try {
            Class<?> type = Class.forName("mod.azure.azurelib.rewrite.AzResourceCache", false, AzureAssets.class.getClassLoader());
            return (Set<String>) type.getField("EXCLUDED_NAMESPACES").get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return Set.of();
        }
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

    public static Object cached(Object cache, ResourceLocation location) {
        String name = NAMES.get(cache.getClass());
        if (name == null) {
            return null;
        }
        if (probing) {
            HOOKED.add(name);
            return null;
        }
        LazyAssetMap<?> lazy = LazyAssets.map(name);
        return lazy != null ? lazy.get(location) : null;
    }

    public static boolean lazy(Object cache) {
        String name = NAMES.get(cache.getClass());
        return name != null && LazyAssets.map(name) != null;
    }
}
