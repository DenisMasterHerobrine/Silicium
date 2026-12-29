package dev.denismasterherobrine.silicium.compat.modernfix;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModernFixStateModels {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String HOLDER = "org.embeddedt.modernfix.duck.IModelHoldingBlockState";

    private ModernFixStateModels() {
    }

    public static void afterLoading() {
        if (!FeatureManager.isEnabled(Feature.MODERNFIX_COMPAT)) {
            return;
        }
        MethodHandle get;
        MethodHandle set;
        try {
            Class<?> holder = Class.forName(HOLDER, false, BlockState.class.getClassLoader());
            if (!holder.isInterface() || !holder.isInstance(Block.BLOCK_STATE_REGISTRY.byId(0))) {
                return; // dynamic resources off: ModernFix's mixin is not applied to block states
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            get = lookup.findVirtual(holder, "mfix$getModel", MethodType.methodType(BakedModel.class));
            set = lookup.findVirtual(holder, "mfix$setModel", MethodType.methodType(void.class, BakedModel.class));
        } catch (ClassNotFoundException e) {
            return;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.info("[Silicium] ModernFix: block state models left alone ({})", e.toString());
            return;
        }
        int released = 0;
        try {
            for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
                if (get.invoke(state) != null) {
                    set.invoke(state, (BakedModel) null);
                    released++;
                }
            }
        } catch (Throwable t) {
            LOGGER.info("[Silicium] ModernFix: stopped releasing block state models ({})", t.toString());
        }
        if (released > 0) {
            LOGGER.info("[Silicium] ModernFix: released the cached models of {} block states (looked up again when a state is drawn)",
                    released);
        }
    }
}
