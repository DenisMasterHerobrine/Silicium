package dev.denismasterherobrine.silicium.compat.jei;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.compat.jei.DataComponentPatchAccess;
import dev.denismasterherobrine.silicium.mixin.compat.jei.PatchedDataComponentMapAccess;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.world.item.ItemStack;

public final class SharedComponents {
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final Map<Ingredient, Object> INGREDIENTS = new ConcurrentHashMap<>();
    private static final Map<DataComponentPatch, DataComponentPatch> PATCHES = new ConcurrentHashMap<>();
    private static final LongAdder SHARED_INGREDIENTS = new LongAdder();
    private static final LongAdder SHARED_PATCHES = new LongAdder();
    private static volatile long lastUse;
    private static volatile boolean broken;

    static {
        Background.scheduleRepeating(SharedComponents::releaseIfIdle, 30, TimeUnit.SECONDS);
    }

    private record Ingredient(Holder<?> item, DataComponentPatch components, int hash) {
        static Ingredient of(Holder<?> item, DataComponentPatch components) {
            return new Ingredient(item, components, 31 * System.identityHashCode(item) + components.hashCode());
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Ingredient that && that.hash == this.hash && that.item == this.item && that.components.equals(this.components);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private SharedComponents() {
    }

    private static volatile int state;

    private static boolean enabled() {
        int known = state;
        if (known == 0) {
            state = known = FeatureManager.isEnabled(Feature.JEI_COMPAT) ? 1 : 2;
        }
        return known == 1 && !broken;
    }

    public static Object ingredient(Holder<?> item, DataComponentPatch components) {
        if (!enabled() || components.isEmpty()) {
            return null;
        }
        try {
            Object known = INGREDIENTS.get(Ingredient.of(item, components));
            if (known != null) {
                SHARED_INGREDIENTS.increment();
            }
            return known;
        } catch (RuntimeException e) {
            failed(e);
            return null;
        }
    }

    public static void created(Holder<?> item, DataComponentPatch components, Object ingredient) {
        if (!enabled() || components.isEmpty()) {
            return;
        }
        try {
            touch();
            INGREDIENTS.putIfAbsent(Ingredient.of(item, components), ingredient);
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    public static void stacks(List<ItemStack> stacks) {
        if (stacks == null || !enabled()) {
            return;
        }
        try {
            for (ItemStack stack : stacks) {
                if (stack != null && !stack.isEmpty() && stack.getComponents() instanceof PatchedDataComponentMap components) {
                    share(components);
                }
            }
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    private static void share(PatchedDataComponentMap components) {
        DataComponentPatch patch = components.asPatch();
        if (patch.isEmpty()) {
            return;
        }
        DataComponentPatch known = PATCHES.putIfAbsent(patch, patch);
        if (known == null) {
            touch();
        } else if (known != patch) {
            ((PatchedDataComponentMapAccess) (Object) components).silicium$setPatch(((DataComponentPatchAccess) (Object) known).silicium$map());
            SHARED_PATCHES.increment();
        }
    }

    private static void touch() {
        lastUse = System.nanoTime();
    }

    private static void failed(RuntimeException e) {
        broken = true;
        FeatureManager.disableAtRuntime(Feature.JEI_COMPAT, "comparing item components failed: " + e);
        INGREDIENTS.clear();
        PATCHES.clear();
    }

    private static void releaseIfIdle() {
        if ((!INGREDIENTS.isEmpty() || !PATCHES.isEmpty()) && System.nanoTime() - lastUse > IDLE_NANOS) {
            int ingredients = INGREDIENTS.size();
            int patches = PATCHES.size();
            INGREDIENTS.clear();
            PATCHES.clear();
            org.slf4j.LoggerFactory.getLogger("Silicium").info(
                    "[Silicium] JEI: {} recipe ingredients replaced by an equal one ({} distinct), {} item stacks share their components ({} distinct)",
                    SHARED_INGREDIENTS.sumThenReset(), ingredients, SHARED_PATCHES.sumThenReset(), patches);
        }
    }
}
