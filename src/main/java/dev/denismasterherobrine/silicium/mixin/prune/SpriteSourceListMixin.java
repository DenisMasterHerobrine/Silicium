package dev.denismasterherobrine.silicium.mixin.prune;

import dev.denismasterherobrine.silicium.prune.AssetPruning;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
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
    @Unique
    private ResourceLocation silicium$pruneAtlas;

    @Inject(method = "load", at = @At("RETURN"))
    private static void silicium$pruneTag(ResourceManager resources, ResourceLocation atlas, CallbackInfoReturnable<SpriteSourceList> cir) {
        Object list = cir.getReturnValue();
        if (list instanceof SpriteSourceListMixin tagged) {
            tagged.silicium$pruneAtlas = atlas;
        }
    }

    @Inject(method = "list", at = @At("HEAD"))
    private void silicium$pruneListHead(ResourceManager resources, CallbackInfoReturnable<List<Function<SpriteResourceLoader, SpriteContents>>> cir) {
        AssetPruning.beginListing(resources, this.silicium$pruneAtlas);
    }

    @Inject(method = "list", at = @At("RETURN"))
    private void silicium$pruneListReturn(ResourceManager resources, CallbackInfoReturnable<List<Function<SpriteResourceLoader, SpriteContents>>> cir) {
        AssetPruning.endListing();
    }
}
