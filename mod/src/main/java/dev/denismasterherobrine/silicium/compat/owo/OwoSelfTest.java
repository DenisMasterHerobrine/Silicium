package dev.denismasterherobrine.silicium.compat.owo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class OwoSelfTest {
    private OwoSelfTest() {
    }

    public static List<String> run() {
        if (!OwoCompat.skipping()) {
            return List.of("owo: derived component maps kept" + (OwoStackExtension.guardedHandler() == null ? " (handler not changed)" : ""));
        }
        try {
            Method derive = Item.class.getMethod("deriveStackComponents", DataComponentMap.class, DataComponentPatch.Builder.class);
            Field wrapper = null;
            for (Field field : ItemStack.class.getDeclaredFields()) {
                if (field.getType().getName().equals("io.wispforest.owo.ext.DerivedComponentMap")) {
                    wrapper = field;
                }
            }
            if (wrapper == null) {
                return List.of("owo: self-test failed: the wrapper field was not found");
            }
            wrapper.setAccessible(true);
            int items = 0;
            int deriving = 0;
            int wrapped = 0;
            for (Item item : BuiltInRegistries.ITEM) {
                ItemStack stack = new ItemStack(item);
                DataComponentPatch.Builder builder = DataComponentPatch.builder();
                derive.invoke(item, stack.getComponents(), builder);
                if (!builder.build().isEmpty()) {
                    deriving++;
                }
                if (wrapper.get(stack) != null) {
                    wrapped++;
                }
                items++;
            }
            return List.of(String.format(Locale.ROOT, "owo: %d items, %d derive stack components, %d new stacks wrapped", items, deriving, wrapped));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return List.of("owo: self-test failed: " + e);
        }
    }
}
