package dev.denismasterherobrine.silicium.leak;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class WorldLeaks {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final ClassLoader LOADER = WorldLeaks.class.getClassLoader();
    private static final String GRAPPLE_INTEGRATIONS = "com.yyon.grapplinghook.integration.GrappleModIntegrations";
    private static final String GRAPPLE_SABLE = "com.weaversworkshop.grapplemod.compat.sable.SableCompatModule";
    private static final String ORE_STAGES_EVENTS = "dev.behindthescenery.sdm_ore_stages.OreStagesEvents";
    private static final String ORE_STAGES_UTILS = "dev.behindthescenery.sdm_ore_stages.OreStageUtils";
    private static final String POSE_PLAYER = "com.fundamentum.pose.PosePlayer";
    private static final String NERUINA_PERSISTENCE = "com.bawnorton.neruina.handler.PersitanceHandler";

    private static volatile boolean started;
    private static volatile long prunedSubLevels;

    private WorldLeaks() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        Background.scheduleRepeating(WorldLeaks::pruneRemovedSubLevels, 10, TimeUnit.SECONDS);
    }

    private static boolean enabled() {
        return FeatureManager.isEnabled(Feature.LEAK_FIXES);
    }

    public static void onServerStopped(MinecraftServer server) {
        if (!enabled()) {
            return;
        }
        List<String> done = new ArrayList<>();
        if (resetStatic(ORE_STAGES_EVENTS, "server", value -> value == server)) {
            done.add("SDM Ore Stages server");
        }
        if (resetStatic(ORE_STAGES_UTILS, "currentSendPlayer", value -> true)) {
            done.add("SDM Ore Stages player");
        }
        if (resetStatic(NERUINA_PERSISTENCE, "level", value -> value instanceof ServerLevel level && level.getServer() == server)) {
            done.add("Neruina level");
        }
        Map<?, ?> lastSeen = instanceField(staticField(GRAPPLE_SABLE, "instance"), "lastSeen", Map.class);
        if (lastSeen != null && !lastSeen.isEmpty()) {
            lastSeen.clear();
            done.add("Grappling Hook level map");
        }
        int tracked = pruneTracked(level -> level == null || !level.isClientSide());
        if (tracked > 0) {
            done.add(tracked + " Grappling Hook server sub-levels");
        }
        if (!done.isEmpty()) {
            LOGGER.info("[Silicium] Released the stopped server from {}", String.join(", ", done));
        }
    }

    public static void onClientLeft() {
        if (!enabled()) {
            return;
        }
        List<String> done = new ArrayList<>();
        int tracked = pruneTracked(level -> level == null || level.isClientSide());
        if (tracked > 0) {
            done.add(tracked + " Grappling Hook client sub-levels");
        }
        Map<?, ?> states = staticField(POSE_PLAYER, "STATES") instanceof Map<?, ?> map ? map : null;
        if (states != null && resetStatic(POSE_PLAYER, "statesLevel", value -> true)) {
            states.clear();
            done.add("Fundamentum poses");
        }
        if (!done.isEmpty()) {
            LOGGER.info("[Silicium] Released the closed client level from {}", String.join(", ", done));
        }
    }

    private static void pruneRemovedSubLevels() {
        if (enabled()) {
            pruneTracked(null);
        }
    }

    public static long prunedSubLevels() {
        return prunedSubLevels;
    }

    private static int pruneTracked(Predicate<Level> levelFilter) {
        Object integration = staticField(GRAPPLE_INTEGRATIONS, "subLevelIntegration");
        Map<?, ?> tracked = instanceField(integration, "tracked", Map.class);
        if (tracked == null || tracked.isEmpty() || !tracked.getClass().getName().startsWith("java.util.concurrent.")) {
            return 0;
        }
        int[] removed = {0};
        tracked.values().removeIf(entry -> {
            Object subLevel = instanceField(entry, "subLevel", Object.class);
            boolean drop = levelFilter != null
                    ? levelFilter.test(instanceField(entry, "level", Level.class))
                    : subLevel != null && booleanField(subLevel, "isRemoved");
            if (drop) {
                removed[0]++;
            }
            return drop;
        });
        if (removed[0] > 0) {
            prunedSubLevels += removed[0];
        }
        return removed[0];
    }

    private static Field field(Class<?> owner, String name) {
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static Object staticField(String className, String name) {
        try {
            Class<?> owner = UnsafeAccess.initializedClass(className, LOADER);
            Field f = owner == null ? null : field(owner, name);
            if (f == null || !Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                return null;
            }
            Unsafe u = UnsafeAccess.unsafe();
            return u.getObjectVolatile(u.staticFieldBase(f), u.staticFieldOffset(f));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static boolean resetStatic(String className, String name, Predicate<Object> accept) {
        try {
            Class<?> owner = UnsafeAccess.initializedClass(className, LOADER);
            Field f = owner == null ? null : field(owner, name);
            if (f == null || !Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers()) || f.getType().isPrimitive()) {
                return false;
            }
            Unsafe u = UnsafeAccess.unsafe();
            Object base = u.staticFieldBase(f);
            long offset = u.staticFieldOffset(f);
            Object value = u.getObjectVolatile(base, offset);
            if (value == null || !accept.test(value)) {
                return false;
            }
            return u.compareAndSwapObject(base, offset, value, null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.debug("[Silicium] Could not reset {}.{}", className, name, e);
            return false;
        }
    }

    private static <T> T instanceField(Object holder, String name, Class<T> type) {
        if (holder == null) {
            return null;
        }
        try {
            Field f = field(holder.getClass(), name);
            if (f == null || Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                return null;
            }
            Unsafe u = UnsafeAccess.unsafe();
            Object value = u.getObjectVolatile(holder, u.objectFieldOffset(f));
            return type.isInstance(value) ? type.cast(value) : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static boolean booleanField(Object holder, String name) {
        try {
            Field f = field(holder.getClass(), name);
            if (f == null || Modifier.isStatic(f.getModifiers()) || f.getType() != boolean.class) {
                return false;
            }
            Unsafe u = UnsafeAccess.unsafe();
            return u.getBooleanVolatile(holder, u.objectFieldOffset(f));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }
}
