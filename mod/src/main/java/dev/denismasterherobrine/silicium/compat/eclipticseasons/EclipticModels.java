package dev.denismasterherobrine.silicium.compat.eclipticseasons;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EclipticModels {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String MANAGER = "com.teamtea.eclipticseasons.client.core.ExtraModelManager";
    private static final Set<String> EMULATED = Set.of("org.embeddedt.modernfix.neoforge.dynresources.ModelBakeEventHelper$EmulatedModelRegistry",
            "org.embeddedt.modernfix.forge.dynresources.ModelBakeEventHelper_NeoForge$EmulatedModelRegistry");

    private EclipticModels() {
    }

    public static void afterLoading() {
        if (!FeatureManager.isEnabled(Feature.ECLIPTIC_COMPAT)) {
            return;
        }
        try {
            Class<?> manager = Class.forName(MANAGER, false, EclipticModels.class.getClassLoader());
            Field field = manager.getDeclaredField("models");
            if (!Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers()) || field.getType() != Map.class) {
                throw new NoSuchFieldException("models is not a static Map");
            }
            field.setAccessible(true);
            Object models = field.get(null);
            if (models == null || !EMULATED.contains(models.getClass().getName())) {
                return;
            }
            Method delegate = models.getClass().getDeclaredMethod("delegate");
            if (!Map.class.isAssignableFrom(delegate.getReturnType())) {
                throw new NoSuchMethodException("delegate() does not return a Map");
            }
            delegate.setAccessible(true);
            Object real = delegate.invoke(models);
            if (real instanceof Map<?, ?> && real != models) {
                field.set(null, real);
                LOGGER.info("[Silicium] Ecliptic Seasons: looks its models up in the model map itself instead of ModernFix's bake-event stand-in");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            FeatureManager.disableAtRuntime(Feature.ECLIPTIC_COMPAT, "Ecliptic Seasons' or ModernFix's model classes changed: " + e);
        }
    }
}
