package dev.denismasterherobrine.silicium.bakery;

import dev.denismasterherobrine.silicium.client.Game;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.VarHandle;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Forge 1.20.1 and NeoForge since 1.21.4: drops the model manager's reference to the finished model bakery.
public final class BakeryRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FIELD = "modelBakery";

    private static VarHandle field;
    private static volatile WeakReference<ModelBakery> released;

    private BakeryRelease() {
    }

    // The reference is set while resources load, which an overlay covers until the models are in use.
    public static void tick(Minecraft minecraft) {
        if (Game.overlay(minecraft) != null || !FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM)) {
            return;
        }
        try {
            ModelBakery bakery = take(minecraft.getModelManager());
            if (bakery != null) {
                released = new WeakReference<>(bakery);
                LOGGER.info("[Silicium] The model manager no longer keeps the finished model bakery");
            }
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.MODEL_BAKERY_TRIM, "releasing the model bakery failed: " + t);
        }
    }

    private static ModelBakery take(ModelManager manager) throws ReflectiveOperationException {
        if (field == null) {
            //? if >=1.21.4 {
            /*field = UnsafeAccess.trustedLookup().findVarHandle(ModelManager.class, FIELD, AtomicReference.class);
            *///?} else {
            field = UnsafeAccess.trustedLookup().findVarHandle(ModelManager.class, FIELD, ModelBakery.class);
            //?}
        }
        //? if >=1.21.4 {
        /*AtomicReference<?> reference = (AtomicReference<?>) field.get(manager);
        return reference.get() != null ? (ModelBakery) reference.getAndSet(null) : null;
        *///?} else {
        ModelBakery bakery = (ModelBakery) field.get(manager);
        if (bakery != null) {
            field.set(manager, (ModelBakery) null);
        }
        return bakery;
        //?}
    }

    // A new object for every release.
    public static Object last() {
        return released;
    }

    // Meant to run after a full collection.
    public static List<String> selfTest() {
        WeakReference<ModelBakery> last = released;
        if (last == null) {
            return List.of("model bakery: not released");
        }
        return List.of("model bakery: " + (last.get() == null ? "released and collected" : "released, but something else still uses it (expected with NeoForge since 26.1)"));
    }
}
