package dev.denismasterherobrine.silicium.compat.zeta;

import com.google.common.collect.Multimap;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ZetaRecipeCrawl {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String HANDLER = "org.violetmoon.zeta.util.handler.RecipeCrawlHandler";

    private record Fields(Object mutex, List<?> pending, Multimap<?, ?> digestion, Multimap<?, ?> backwards) {
    }

    private static volatile Fields fields;
    private static volatile boolean failed;
    private static volatile boolean logged;

    private ZetaRecipeCrawl() {
    }

    public static void afterTick() {
        if (failed || !FeatureManager.isEnabled(Feature.ZETA_COMPAT)) {
            return;
        }
        Fields f = fields;
        if (f == null && (f = resolve()) == null) {
            return;
        }
        Multimap<?, ?> digestion = f.digestion();
        Multimap<?, ?> backwards = f.backwards();
        if (digestion.isEmpty() && backwards.isEmpty()) {
            return;
        }
        int entries;
        synchronized (f.mutex()) {
            if (!f.pending().isEmpty()) {
                return;
            }
            entries = digestion.size() + backwards.size();
            digestion.clear();
            backwards.clear();
        }
        if (!logged) {
            logged = true;
            LOGGER.info("[Silicium] Zeta: released the recipe digest after its listeners ran ({} entries)", entries);
        }
    }

    private static synchronized Fields resolve() {
        if (fields != null || failed) {
            return fields;
        }
        try {
            Class<?> handler = Class.forName(HANDLER, false, ZetaRecipeCrawl.class.getClassLoader());
            Object mutex = staticField(handler, "mutex", Object.class);
            Object pending = staticField(handler, "vanillaRecipesToLazyDigest", List.class);
            Object digestion = staticField(handler, "vanillaRecipeDigestion", Multimap.class);
            Object backwards = staticField(handler, "backwardsVanillaDigestion", Multimap.class);
            fields = new Fields(mutex, (List<?>) pending, (Multimap<?, ?>) digestion, (Multimap<?, ?>) backwards);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            FeatureManager.disableAtRuntime(Feature.ZETA_COMPAT, "Zeta's RecipeCrawlHandler changed: " + e);
        }
        return fields;
    }

    private static Object staticField(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (!Modifier.isStatic(field.getModifiers()) || !Modifier.isFinal(field.getModifiers()) || field.getType() != type) {
            throw new NoSuchFieldException(name + " is not a static final " + type.getSimpleName());
        }
        field.setAccessible(true);
        Object value = field.get(null);
        if (value == null) {
            throw new NoSuchFieldException(name + " is null");
        }
        return value;
    }
}
