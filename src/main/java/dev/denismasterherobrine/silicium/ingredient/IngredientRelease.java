package dev.denismasterherobrine.silicium.ingredient;

import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;
import sun.misc.Unsafe;

public final class IngredientRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String INGREDIENT = "net/minecraft/world/item/crafting/Ingredient";
    private static final long EPOCH_SECONDS = 10;
    private static final int PLAY_AGE = 30;
    private static final int PASS_EPOCHS = 3;
    private static final int IDLE_AGE = 3;
    private static final Set<String> GUARDED = Set.of("getItems()[Lnet/minecraft/world/item/ItemStack;",
            "getStackingIds()Lit/unimi/dsi/fastutil/ints/IntList;");
    private static final Set<String> FIELDS = Set.of("itemStacks", "stackingIds");

    public static int epoch;

    private static final Object LOCK = new Object();
    private static ArrayList<WeakReference<ReleasableIngredient>> tracked = new ArrayList<>();
    private static final AtomicLong RELEASED = new AtomicLong();
    private static volatile long[] foreignCacheOffsets = new long[0];
    private static volatile List<String> foreignCacheNames = List.of();
    private static volatile BooleanSupplier inWorld = () -> false;
    private static volatile boolean started;

    private IngredientRelease() {
    }

    public static void track(ReleasableIngredient ingredient) {
        synchronized (LOCK) {
            tracked.add(new WeakReference<>(ingredient));
        }
    }

    public static synchronized void start(BooleanSupplier worldLoaded) {
        if (started) {
            return;
        }
        started = true;
        if (!SiliciumBootstrap.mixinsApplied(Feature.INGREDIENT_RELEASE) || !FeatureManager.isEnabled(Feature.INGREDIENT_RELEASE)) {
            return;
        }
        try {
            String problem = foreignReads();
            if (problem != null) {
                FeatureManager.disableAtRuntime(Feature.INGREDIENT_RELEASE, problem);
                return;
            }
            findForeignCaches();
            epoch = 1;
            Ingredient.EMPTY.getItems();
            if (((Object) Ingredient.EMPTY instanceof ReleasableIngredient probe) && probe.silicium$used() == 1) {
                inWorld = worldLoaded;
                Background.scheduleRepeating(IngredientRelease::tick, EPOCH_SECONDS, TimeUnit.SECONDS);
                MemoryReturn.onIdle(() -> pass(IDLE_AGE, "idle"));
                LOGGER.debug("[Silicium] Releasing unused ingredient item lists{}", foreignCacheNames.isEmpty() ? ""
                        : " (also clearing " + String.join(", ", foreignCacheNames) + ")");
            } else {
                epoch = 0;
                FeatureManager.disableAtRuntime(Feature.INGREDIENT_RELEASE, "the Ingredient.getItems hook is not active");
            }
        } catch (Throwable t) {
            epoch = 0;
            FeatureManager.disableAtRuntime(Feature.INGREDIENT_RELEASE, "setting up the ingredient release failed: " + t);
        }
    }

    private static void tick() {
        int now = ++epoch;
        if (now % PASS_EPOCHS == 0) {
            pass(PLAY_AGE, "not used for five minutes");
        }
    }

    private static void pass(int age, String reason) {
        if (epoch == 0 || MemoryReturn.isLoading() || FeatureManager.isRuntimeDisabled(Feature.INGREDIENT_RELEASE)
                || !inWorld.getAsBoolean()) {
            return;
        }
        ArrayList<WeakReference<ReleasableIngredient>> snapshot;
        synchronized (LOCK) {
            snapshot = tracked;
            tracked = new ArrayList<>();
        }
        int now = epoch;
        int released = 0;
        ArrayList<WeakReference<ReleasableIngredient>> keep = new ArrayList<>();
        for (WeakReference<ReleasableIngredient> ref : snapshot) {
            ReleasableIngredient ingredient = ref.get();
            if (ingredient == null) {
                continue;
            }
            int used = ingredient.silicium$used();
            if (used == 0) {
                continue;
            }
            if (now - used >= age) {
                ingredient.silicium$release();
                released++;
            } else {
                keep.add(ref);
            }
        }
        synchronized (LOCK) {
            tracked.addAll(keep);
            tracked.trimToSize();
        }
        if (released > 0) {
            RELEASED.addAndGet(released);
            LOGGER.info("[Silicium] Released the item lists of {} recipe ingredients ({}), {} still in use", released, reason, keep.size());
        }
    }

    public static void clearForeignCaches(Object ingredient) {
        long[] offsets = foreignCacheOffsets;
        if (offsets.length == 0) {
            return;
        }
        try {
            Unsafe unsafe = UnsafeAccess.unsafe();
            for (long offset : offsets) {
                if (unsafe.getObjectVolatile(ingredient, offset) instanceof Reference<?> reference) {
                    reference.clear();
                }
            }
        } catch (ReflectiveOperationException e) {
            // UnsafeAccess worked when the offsets were found
        }
    }

    @SuppressWarnings("deprecation")
    private static void findForeignCaches() throws ReflectiveOperationException {
        List<Long> offsets = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Unsafe unsafe = UnsafeAccess.unsafe();
        for (Field field : Ingredient.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !SoftReference.class.isAssignableFrom(field.getType())
                    || referent(field.getGenericType()) != ItemStack[].class) {
                continue;
            }
            offsets.add(unsafe.objectFieldOffset(field));
            names.add(field.getName());
        }
        long[] array = new long[offsets.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = offsets.get(i);
        }
        foreignCacheOffsets = array;
        foreignCacheNames = List.copyOf(names);
    }

    private static Type referent(Type type) {
        Type current = type;
        while (current != null) {
            if (current instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw
                    && (raw == SoftReference.class || raw == Reference.class)) {
                return parameterized.getActualTypeArguments()[0];
            }
            Class<?> type1 = current instanceof Class<?> c ? c
                    : current instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw ? raw : null;
            if (type1 == null || type1 == Object.class) {
                return null;
            }
            current = type1.getGenericSuperclass();
        }
        return null;
    }

    private static String foreignReads() {
        ClassInfo info = ClassInfo.fromCache(INGREDIENT);
        if (info == null) {
            return "the mixins applied to Ingredient could not be inspected";
        }
        for (IMixinInfo mixin : info.getAppliedMixins()) {
            if (MixinIntrospector.isOwn(mixin.getClassName())) {
                continue;
            }
            ClassNode node;
            try {
                node = mixin.getClassNode(0);
            } catch (RuntimeException e) {
                return "the mixin " + mixin.getClassName() + " in Ingredient could not be read";
            }
            for (MethodNode method : node.methods) {
                if (GUARDED.contains(method.name + method.desc)) {
                    continue;
                }
                if (method.instructions.size() == 0 && namesField(method)) {
                    return mixin.getClassName() + "." + method.name + " is an accessor for Ingredient's item lists";
                }
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field && FIELDS.contains(field.name)) {
                        return mixin.getClassName() + "." + method.name + " reads Ingredient." + field.name;
                    }
                }
            }
        }
        return null;
    }

    public static List<String> selfTest(net.minecraft.world.item.crafting.RecipeManager recipes) {
        if (epoch == 0) {
            return List.of("ingredients: release not active");
        }
        int checked = 0;
        int mismatched = 0;
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (net.minecraft.world.item.crafting.RecipeHolder<?> holder : recipes.getRecipes()) {
            for (Ingredient ingredient : holder.value().getIngredients()) {
                if (checked >= 2000 || ingredient.isEmpty() || !seen.add(ingredient) || !((Object) ingredient instanceof ReleasableIngredient releasable)) {
                    continue;
                }
                List<String> before = describe(ingredient.getItems());
                List<Integer> stackingBefore = List.copyOf(ingredient.getStackingIds());
                releasable.silicium$release();
                List<String> after = describe(ingredient.getItems());
                List<Integer> stackingAfter = List.copyOf(ingredient.getStackingIds());
                checked++;
                if (!before.equals(after) || !stackingBefore.equals(stackingAfter)) {
                    if (++mismatched <= 3) {
                        LOGGER.warn("[Silicium] Self-test: ingredient of {} differs after release:\n  before: {}\n  after:  {}", holder.id(), before, after);
                    }
                }
            }
        }
        return List.of(String.format(Locale.ROOT, "ingredients: %d item lists released and computed again, %d differ", checked, mismatched));
    }

    private static List<String> describe(ItemStack[] stacks) {
        List<String> out = new ArrayList<>(stacks.length);
        for (ItemStack stack : stacks) {
            out.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + stack.getCount() + stack.getComponentsPatch());
        }
        return out;
    }

    private static boolean namesField(MethodNode method) {
        String name = method.name.toLowerCase(Locale.ROOT);
        if (name.contains("itemstacks") || name.contains("stackingids")) {
            return true;
        }
        List<org.objectweb.asm.tree.AnnotationNode> annotations = new ArrayList<>();
        if (method.visibleAnnotations != null) {
            annotations.addAll(method.visibleAnnotations);
        }
        if (method.invisibleAnnotations != null) {
            annotations.addAll(method.invisibleAnnotations);
        }
        for (org.objectweb.asm.tree.AnnotationNode annotation : annotations) {
            if (annotation.values != null && annotation.values.stream().anyMatch(value -> FIELDS.contains(String.valueOf(value)))) {
                return true;
            }
        }
        return false;
    }

    public static List<String> statusLines() {
        if (epoch == 0) {
            return List.of();
        }
        int size;
        synchronized (LOCK) {
            size = tracked.size();
        }
        return List.of(String.format(Locale.ROOT, "Recipe ingredients: %d item lists in use, %d released so far", size, RELEASED.get()));
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("ingredientListsReleased", RELEASED.get());
        synchronized (LOCK) {
            result.put("ingredientListsTracked", tracked.size());
        }
    }
}
