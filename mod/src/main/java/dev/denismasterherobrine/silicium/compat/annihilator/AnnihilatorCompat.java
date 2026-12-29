package dev.denismasterherobrine.silicium.compat.annihilator;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AnnihilatorCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String REMOVALS = "dev.denismasterherobrine.dominionannihilator.core.Removals";
    private static final MethodHandle REMOVED_IDS = find("absentIds", "removedIds");

    private AnnihilatorCompat() {
    }

    private static MethodHandle find(String... names) {
        for (String name : names) {
            try {
                Class<?> removals = Class.forName(REMOVALS, true, AnnihilatorCompat.class.getClassLoader());
                return MethodHandles.publicLookup().findStatic(removals, name, MethodType.methodType(Set.class, ResourceKey.class));
            } catch (ClassNotFoundException e) {
                return null;
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.debug("[Silicium] Asset pruning: Dominion Annihilator has no {}", name, e);
            }
        }
        return null;
    }

    public static Set<ResourceLocation> removedBlocks() {
        return removed(Registries.BLOCK);
    }

    public static Set<ResourceLocation> removedItems() {
        return removed(Registries.ITEM);
    }

    @SuppressWarnings("unchecked")
    private static Set<ResourceLocation> removed(ResourceKey<? extends Registry<?>> registry) {
        if (REMOVED_IDS == null) {
            return Set.of();
        }
        try {
            return (Set<ResourceLocation>) REMOVED_IDS.invoke(registry);
        } catch (Throwable t) {
            LOGGER.debug("[Silicium] Asset pruning: Dominion Annihilator does not say what it removed", t);
            return Set.of();
        }
    }
}
