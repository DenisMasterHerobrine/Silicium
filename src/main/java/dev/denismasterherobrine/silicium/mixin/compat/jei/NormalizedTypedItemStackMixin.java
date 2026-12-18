package dev.denismasterherobrine.silicium.mixin.compat.jei;

import dev.denismasterherobrine.silicium.compat.jei.SharedComponents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.common.ingredients.itemStacks.NormalizedTypedItemStack", remap = false)
public abstract class NormalizedTypedItemStackMixin {
    @Inject(method = "create(Lnet/minecraft/core/Holder;Lnet/minecraft/core/component/DataComponentPatch;)Lmezz/jei/common/ingredients/itemStacks/TypedItemStack;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void silicium$known(Holder<?> item, DataComponentPatch components, CallbackInfoReturnable<Object> cir) {
        Object known = SharedComponents.ingredient(item, components);
        if (known != null) {
            cir.setReturnValue(known);
        }
    }

    @Inject(method = "create(Lnet/minecraft/core/Holder;Lnet/minecraft/core/component/DataComponentPatch;)Lmezz/jei/common/ingredients/itemStacks/TypedItemStack;",
            at = @At("RETURN"), require = 0)
    private static void silicium$created(Holder<?> item, DataComponentPatch components, CallbackInfoReturnable<Object> cir) {
        SharedComponents.created(item, components, cir.getReturnValue());
    }
}
