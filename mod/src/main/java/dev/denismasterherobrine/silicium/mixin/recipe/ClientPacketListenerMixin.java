package dev.denismasterherobrine.silicium.mixin.recipe;

import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import java.util.List;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Shadow
    public abstract RegistryAccess.Frozen registryAccess();

    @ModifyArg(method = "handleUpdateRecipes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager;replaceRecipes(Ljava/lang/Iterable;)V"))
    private Iterable<RecipeHolder<?>> silicium$share(Iterable<RecipeHolder<?>> recipes) {
        return recipes instanceof List<RecipeHolder<?>> list ? SharedRecipes.share(list, this.registryAccess()) : recipes;
    }
}
