package dev.denismasterherobrine.silicium.mixin.recipe;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.denismasterherobrine.silicium.recipe.SharedRecipes;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// Where the loader takes the recipes out of the packet of RecipePayloadMixin.
@Pseudo
//? if fabric {
/*@Mixin(targets = "net.fabricmc.fabric.impl.recipe.sync.client.RecipeSyncImplClient", remap = false)
*///?} elif >=1.21.11 {
/*@Mixin(targets = "net.neoforged.neoforge.client.network.ClientPayloadHandler", remap = false)
*///?} else {
@Mixin(targets = "net.neoforged.neoforge.network.handlers.ClientPayloadHandler", remap = false)
//?}
public abstract class RecipeReceiverMixin {
    //? if fabric && >=26.1 {
    /*@ModifyExpressionValue(method = "onRecipeSyncPacket", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/fabricmc/fabric/impl/recipe/sync/ClientboundRecipeSyncPayload$Entry;recipes()Ljava/util/List;"))
    *///?} elif fabric {
    /*@ModifyExpressionValue(method = "onRecipeSyncPacket", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/fabricmc/fabric/impl/recipe/sync/RecipeSyncPayloadS2C$Entry;recipes()Ljava/util/List;"))
    *///?} else {
    @ModifyExpressionValue(method = "handle(Lnet/neoforged/neoforge/network/payload/RecipeContentPayload;"
            + "Lnet/neoforged/neoforge/network/handling/IPayloadContext;)V", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/neoforged/neoforge/network/payload/RecipeContentPayload;recipes()Ljava/util/List;"))
    //?}
    private static List<RecipeHolder<?>> silicium$share(List<RecipeHolder<?>> recipes) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return SharedRecipes.share(recipes, connection != null ? connection.registryAccess() : null);
    }
}
