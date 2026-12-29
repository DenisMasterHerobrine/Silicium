package dev.denismasterherobrine.silicium.mixin.recipe;

import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientboundUpdateRecipesPacket.class)
public abstract class RecipePacketMixin {
    @Shadow
    @Final
    private List<RecipeHolder<?>> recipes;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$created(CallbackInfo ci) {
        SharedRecipes.created(this.recipes);
    }
}
