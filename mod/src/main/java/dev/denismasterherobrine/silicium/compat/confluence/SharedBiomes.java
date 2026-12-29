package dev.denismasterherobrine.silicium.compat.confluence;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

public final class SharedBiomes {
    private static final int MAX_BIOMES = 2048;
    private static final Map<Object, PalettedContainer<?>> BY_BIOME = new ConcurrentHashMap<>();
    private static final MethodHandle GET;
    private static final MethodHandle SET;
    private static volatile int state;

    static {
        MethodHandle get = null;
        MethodHandle set = null;
        try {
            Class<?> section = Class.forName("org.confluence.lib.mixed.ILevelChunkSection", false, SharedBiomes.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            get = lookup.findVirtual(section, "confluence$getBackupBiome", MethodType.methodType(PalettedContainerRO.class))
                    .asType(MethodType.methodType(PalettedContainerRO.class, Object.class));
            set = lookup.findVirtual(section, "confluence$setBackupBiome", MethodType.methodType(void.class, PalettedContainerRO.class))
                    .asType(MethodType.methodType(void.class, Object.class, PalettedContainerRO.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            state = 2;
        }
        GET = get;
        SET = set;
    }

    private SharedBiomes() {
    }

    public static void backupSet(Object section) {
        if (state == 2) {
            return;
        }
        try {
            PalettedContainerRO<?> backup = (PalettedContainerRO<?>) GET.invokeExact(section);
            if (backup != null) {
                PalettedContainerRO<?> shared = share(backup);
                if (shared != backup) {
                    SET.invokeExact(section, shared);
                }
            }
        } catch (Throwable t) {
            state = 2;
            FeatureManager.disableAtRuntime(Feature.CONFLUENCE_COMPAT, "sharing a section's biomes failed: " + t);
        }
    }

    public static PalettedContainerRO<?> share(PalettedContainerRO<?> biomes) {
        if (!(biomes instanceof PalettedContainer<?> container) || !usable(container)) {
            return biomes;
        }
        Object single = single(container);
        if (single == null) {
            return biomes;
        }
        PalettedContainer<?> known = BY_BIOME.get(single);
        if (known != null) {
            return known;
        }
        if (BY_BIOME.size() >= MAX_BIOMES) {
            BY_BIOME.clear();
        }
        PalettedContainer<?> raced = BY_BIOME.putIfAbsent(single, container);
        return raced != null ? raced : container;
    }

    private static <T> Object single(PalettedContainer<T> biomes) {
        Object[] value = new Object[1];
        int[] values = new int[1];
        biomes.count((biome, count) -> {
            value[0] = biome;
            values[0]++;
        });
        return values[0] == 1 ? value[0] : null;
    }

    private static boolean usable(PalettedContainer<?> biomes) {
        int known = state;
        if (known == 0) {
            state = known = FeatureManager.isEnabled(Feature.CONFLUENCE_COMPAT) && unguarded(biomes) ? 1 : 2;
        }
        return known == 1;
    }

    private static boolean unguarded(PalettedContainer<?> biomes) {
        try {
            return UnsafeAccess.trustedLookup().findVarHandle(PalettedContainer.class, "threadingDetector", ThreadingDetector.class).get(biomes) == null;
        } catch (NoSuchFieldException e) {
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public static void clear() {
        BY_BIOME.clear();
    }
}
