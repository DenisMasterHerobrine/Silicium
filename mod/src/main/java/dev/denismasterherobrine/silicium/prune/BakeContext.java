package dev.denismasterherobrine.silicium.prune;

import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class BakeContext {
    private static final ThreadLocal<ModelResourceLocation[]> CURRENT = ThreadLocal.withInitial(() -> new ModelResourceLocation[1]);

    private BakeContext() {
    }

    public static ModelResourceLocation enter(ModelResourceLocation model) {
        ModelResourceLocation[] current = CURRENT.get();
        ModelResourceLocation outer = current[0];
        current[0] = model;
        return outer;
    }

    public static void exit(ModelResourceLocation outer) {
        CURRENT.get()[0] = outer;
    }

    static ModelResourceLocation current() {
        return CURRENT.get()[0];
    }

    static ResourceLocation unregisteredItem() {
        ModelResourceLocation model = current();
        return model != null && ModelResourceLocation.INVENTORY_VARIANT.equals(model.variant())
                && !BuiltInRegistries.ITEM.keySet().contains(model.id()) ? model.id() : null;
    }
}
