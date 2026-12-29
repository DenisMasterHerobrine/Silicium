package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.sugar.Local;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import java.util.List;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpriteSourceList.class)
public abstract class SpriteSourceListMixin {
    // NeoForge keeps the game's method and has it call its own.
    //? if neoforge && >=1.21.11 {
    /*@Unique
    private static final String SILICIUM$LIST = "list(Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/Set;)Ljava/util/List;";
    *///?} else {
    @Unique
    private static final String SILICIUM$LIST = "list";
    //?}

    @Unique
    private ResourceLocation silicium$pruneAtlas;

    @Inject(method = "load", at = @At("RETURN"))
    private static void silicium$pruneTag(ResourceManager resources, ResourceLocation atlas, CallbackInfoReturnable<SpriteSourceList> cir) {
        Object list = cir.getReturnValue();
        if (list instanceof SpriteSourceListMixin tagged) {
            tagged.silicium$pruneAtlas = atlas;
        }
    }

    @Inject(method = SILICIUM$LIST, at = @At("HEAD"))
    private void silicium$pruneListHead(CallbackInfoReturnable<List<?>> cir, @Local(argsOnly = true) ResourceManager resources) {
        AssetPruning.beginListing(resources, this.silicium$pruneAtlas);
    }

    @Inject(method = SILICIUM$LIST, at = @At("RETURN"))
    private void silicium$pruneListReturn(CallbackInfoReturnable<List<?>> cir) {
        AssetPruning.endListing();
    }
}
