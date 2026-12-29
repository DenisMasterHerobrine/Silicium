package dev.denismasterherobrine.silicium.compat.hammerlib;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HammerLibScanIndex {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String REGISTRY = "org.zeith.hammerlib.annotations.ap.AnnotationProcessorRegistry";
    private static volatile boolean done;

    private HammerLibScanIndex() {
    }

    public static void afterLoading() {
        if (done || !FeatureManager.isEnabled(Feature.HAMMERLIB_COMPAT)) {
            return;
        }
        done = true;
        try {
            // Reading the field of an uninitialized class would build the index.
            Class<?> registry = UnsafeAccess.initializedClass(REGISTRY, HammerLibScanIndex.class.getClassLoader());
            if (registry == null) {
                return;
            }
            Field field = registry.getDeclaredField("SCANNED");
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != Map.class) {
                throw new NoSuchFieldException("SCANNED is not a static Map");
            }
            field.setAccessible(true);
            if (field.get(null) instanceof HashMap<?, ?> scanned && !scanned.isEmpty()) {
                int entries = scanned.size();
                synchronized (scanned) {
                    scanned.clear();
                }
                LOGGER.info("[Silicium] HammerLib: emptied its annotation index after registration ({} annotated elements)", entries);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            FeatureManager.disableAtRuntime(Feature.HAMMERLIB_COMPAT, "HammerLib's AnnotationProcessorRegistry changed: " + e);
        }
    }
}
