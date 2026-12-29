package dev.denismasterherobrine.silicium.mixin.recipe;

import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The packet the loader sends the recipes with, since 1.21.2. Fabric's is in Fabric API, which need not be installed.
@Pseudo
//? if fabric && >=26.1 {
/*@Mixin(targets = "net.fabricmc.fabric.impl.recipe.sync.ClientboundRecipeSyncPayload$Entry", remap = false)
*///?} elif fabric {
/*@Mixin(targets = "net.fabricmc.fabric.impl.recipe.sync.RecipeSyncPayloadS2C$Entry", remap = false)
*///?} else {
@Mixin(targets = "net.neoforged.neoforge.network.payload.RecipeContentPayload", remap = false)
//?}
public abstract class RecipePayloadMixin {
    @Shadow(remap = false)
    @Final
    private List<RecipeHolder<?>> recipes;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void silicium$created(CallbackInfo ci) {
        SharedRecipes.created(this.recipes);
    }
}
