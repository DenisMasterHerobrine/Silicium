package dev.denismasterherobrine.silicium.mixin.ingredient;

import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.ingredient.ReleasableIngredient;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Ingredient.class)
public abstract class IngredientMixin implements ReleasableIngredient {
    @Shadow
    private ItemStack[] itemStacks;

    @Shadow
    private IntList stackingIds;

    @Unique
    private int silicium$used;

    @Inject(method = "getItems", at = @At("RETURN"), cancellable = true)
    private void silicium$itemsComputed(CallbackInfoReturnable<ItemStack[]> cir) {
        if (cir.getReturnValue() == null) {
            // Released between the method's check and its return: compute it again
            cir.setReturnValue(((Ingredient) (Object) this).getItems());
            return;
        }
        int epoch = IngredientRelease.epoch;
        int used = this.silicium$used;
        if (used != epoch) {
            this.silicium$used = epoch;
            if (used == 0) {
                IngredientRelease.track(this);
            }
        }
    }

    @Inject(method = "getStackingIds", at = @At("RETURN"), cancellable = true)
    private void silicium$stackingIdsComputed(CallbackInfoReturnable<IntList> cir) {
        if (cir.getReturnValue() == null) {
            cir.setReturnValue(((Ingredient) (Object) this).getStackingIds());
        }
    }

    @Override
    public int silicium$used() {
        return this.silicium$used;
    }

    @Override
    public void silicium$release() {
        this.silicium$used = 0;
        this.itemStacks = null;
        this.stackingIds = null;
        IngredientRelease.clearForeignCaches(this);
    }
}
