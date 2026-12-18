package dev.denismasterherobrine.silicium.mixin.compat.jei;

import dev.denismasterherobrine.silicium.compat.jei.SharedComponents;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.grindstone.GrindstoneRecipe", remap = false)
public abstract class GrindstoneRecipeMixin {
    @Inject(method = "<init>(Ljava/util/List;Ljava/util/List;Ljava/util/List;IILnet/minecraft/resources/ResourceLocation;)V", at = @At("RETURN"), require = 0)
    private void silicium$share(List<ItemStack> top, List<ItemStack> bottom, List<ItemStack> outputs, int minXp, int maxXp, ResourceLocation uid, CallbackInfo ci) {
        SharedComponents.stacks(top);
        SharedComponents.stacks(bottom);
        SharedComponents.stacks(outputs);
    }
}
