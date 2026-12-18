package dev.denismasterherobrine.silicium.model;

import com.mojang.datafixers.util.Pair;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import net.minecraft.client.resources.model.ModelManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class VanillaLoaderReplay {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    static final Method MODEL_FILE = find("lambda$loadBlockModels$");
    static final Method BLOCKSTATE_FILE = find("lambda$loadBlockStates$");

    private VanillaLoaderReplay() {
    }

    private static Method find(String prefix) {
        Method found = null;
        for (Method method : ModelManager.class.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) && method.getName().startsWith(prefix) && method.getParameterCount() == 1
                    && method.getParameterTypes()[0] == Map.Entry.class && method.getReturnType() == Pair.class) {
                if (found != null) {
                    LOGGER.warn("[Silicium] Ambiguous ModelManager loader step {}; released files are parsed directly", prefix);
                    return null;
                }
                found = method;
            }
        }
        if (found == null) {
            LOGGER.warn("[Silicium] ModelManager loader step {} not found; released files are parsed directly", prefix);
            return null;
        }
        try {
            found.setAccessible(true);
            return found;
        } catch (RuntimeException e) {
            LOGGER.warn("[Silicium] Cannot access ModelManager loader step {}; released files are parsed directly", prefix, e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T run(Method step, Map.Entry<?, ?> entry) throws ReflectiveOperationException {
        Pair<?, ?> result = (Pair<?, ?>) step.invoke(null, entry);
        return result != null ? (T) result.getSecond() : null;
    }
}
