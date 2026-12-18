package dev.denismasterherobrine.silicium.compat.ferritecore;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.vertex.QuadVertices;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FerriteCoreCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String DEDUPLICATOR = "malte0811.ferritecore.impl.Deduplicator";

    private static volatile Set<int[]> cache;
    private static volatile boolean resolved;

    private FerriteCoreCompat() {
    }

    public static boolean skip(BakedQuad quad) {
        return quad != null && QuadVertices.isCompressed(quad) && FeatureManager.isEnabled(Feature.FERRITECORE_COMPAT);
    }

    public static void forget(List<int[]> arrays) {
        if (arrays.isEmpty() || !FeatureManager.isEnabled(Feature.FERRITECORE_COMPAT)) {
            return;
        }
        Set<int[]> set = cache();
        if (set == null) {
            return;
        }
        synchronized (set) {
            for (int[] array : arrays) {
                set.remove(array);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<int[]> cache() {
        if (resolved) {
            return cache;
        }
        synchronized (FerriteCoreCompat.class) {
            if (!resolved) {
                try {
                    Class<?> type = Class.forName(DEDUPLICATOR, false, FerriteCoreCompat.class.getClassLoader());
                    Field field = type.getDeclaredField("BAKED_QUAD_CACHE");
                    if (Modifier.isStatic(field.getModifiers()) && Set.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        cache = (Set<int[]>) field.get(null);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    LOGGER.debug("[Silicium] FerriteCore's quad cache not found", e);
                }
                if (cache == null) {
                    FeatureManager.disableAtRuntime(Feature.FERRITECORE_COMPAT, "FerriteCore's quad cache is not the one Silicium knows");
                }
                resolved = true;
            }
            return cache;
        }
    }
}
