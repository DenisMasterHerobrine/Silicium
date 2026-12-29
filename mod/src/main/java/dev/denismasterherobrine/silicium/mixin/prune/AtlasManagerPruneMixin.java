package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
//? if >=26.1 {
/*import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.model.sprite.SpriteId;
*///?} else {
import net.minecraft.client.resources.model.AtlasManager;
import net.minecraft.client.resources.model.Material;
//?}
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AtlasManager.class)
public abstract class AtlasManagerPruneMixin {
    // Not later: the atlases start to load before or after the models, depending on the mods.
    @Inject(method = "reload", at = @At("HEAD"))
    private void silicium$pruneBegin(PreparableReloadListener.SharedState state, Executor background, PreparableReloadListener.PreparationBarrier barrier,
                                     Executor game, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        AssetPruning.begin(state.resourceManager());
    }

    @WrapOperation(method = "get", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureAtlas;missingSprite()Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
    //? if >=26.1 {
    /*private TextureAtlasSprite silicium$lateSprite(TextureAtlas atlas, Operation<TextureAtlasSprite> original, @Local(argsOnly = true) SpriteId asked) {
    *///?} else {
    private TextureAtlasSprite silicium$lateSprite(TextureAtlas atlas, Operation<TextureAtlasSprite> original, @Local(argsOnly = true) Material asked) {
    //?}
        if (asked.texture() == AssetPruning.PROBE) {
            AssetPruning.probed(2);
            return null;
        }
        // This map was made from the sprites the atlas was stitched with.
        return AssetPruning.anythingLeftOut(atlas) ? atlas.getSprite(asked.texture()) : original.call(atlas);
    }

    @ModifyReturnValue(method = "get", at = @At("RETURN"))
    //? if >=26.1 {
    /*private TextureAtlasSprite silicium$requested(TextureAtlasSprite sprite, SpriteId asked) {
    *///?} else {
    private TextureAtlasSprite silicium$requested(TextureAtlasSprite sprite, Material asked) {
    //?}
        AssetPruning.requested(asked.texture());
        return sprite;
    }
}
