package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.4 {
/*import net.minecraft.server.packs.metadata.MetadataSectionType;
*///?} else {
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
//?}
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderPruneMixin {
    @Shadow
    @Final
    private ResourceLocation location;

    @Shadow
    @Final
    private int maxSupportedTextureSize;

    //? if <1.21.11 {
    @Shadow
    @Final
    private int minWidth;

    @Shadow
    @Final
    private int minHeight;
    //?}

    //? if >=1.21.11 {
    /*@Inject(method = "loadAndStitch", at = @At("HEAD"))
    private void silicium$pruneExpect(ResourceManager resources, ResourceLocation atlas, int mipLevel, Executor executor,
                                      Set<MetadataSectionType<?>> sections,
                                      CallbackInfoReturnable<CompletableFuture<SpriteLoader.Preparations>> cir) {
        AssetPruning.expectAtlas(resources, atlas, this.location, SpriteResourceLoader.create(sections), mipLevel);
    }
    *///?} elif >=1.21.4 {
    /*@Inject(method = "loadAndStitch(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/ResourceLocation;"
            + "ILjava/util/concurrent/Executor;Ljava/util/Collection;)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"))
    private void silicium$pruneExpect(ResourceManager resources, ResourceLocation atlas, int mipLevel, Executor executor,
                                      Collection<MetadataSectionType<?>> sections,
                                      CallbackInfoReturnable<CompletableFuture<SpriteLoader.Preparations>> cir) {
        AssetPruning.expectAtlas(resources, atlas, this.location, SpriteResourceLoader.create(sections), mipLevel);
    }
    *///?} else {
    @Inject(method = "loadAndStitch(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/ResourceLocation;"
            + "ILjava/util/concurrent/Executor;Ljava/util/Collection;)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"))
    private void silicium$pruneExpect(ResourceManager resources, ResourceLocation atlas, int mipLevel, Executor executor,
                                      Collection<MetadataSectionSerializer<?>> sections,
                                      CallbackInfoReturnable<CompletableFuture<SpriteLoader.Preparations>> cir) {
        AssetPruning.expectAtlas(resources, atlas, this.location, SpriteResourceLoader.create(sections), mipLevel);
    }
    //?}

    // NeoForge before 1.21.11 never lowers the level.
    //? if fabric || >=1.21.11 {
    /*@ModifyVariable(method = "stitch", at = @At("HEAD"), argsOnly = true)
    private int silicium$pruneMipLevel(int mipLevel) {
        return AssetPruning.mipLevel(this.location, mipLevel);
    }
    *///?}

    @WrapOperation(method = "stitch", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/Stitcher;getHeight()I"))
    private int silicium$pruneRoom(Stitcher<?> stitcher, Operation<Integer> original, @Local(argsOnly = true) int mipLevel) {
        //? if >=1.21.11 {
        /*StitcherAccess access = (StitcherAccess) stitcher;
        return AssetPruning.heightWithRoom(this.location, stitcher, stitcher.getWidth(), original.call(stitcher), access.silicium$pruneMipLevel(),
                access.silicium$prunePadding(), this.maxSupportedTextureSize);
        *///?} else {
        int height = Math.max(original.call(stitcher), this.minHeight);
        return AssetPruning.heightWithRoom(this.location, stitcher, Math.max(stitcher.getWidth(), this.minWidth), height, mipLevel, 0,
                this.maxSupportedTextureSize);
        //?}
    }

    @Inject(method = "stitch", at = @At("RETURN"))
    private void silicium$pruneStitched(List<SpriteContents> contents, int mipLevel, Executor executor,
                                        CallbackInfoReturnable<SpriteLoader.Preparations> cir) {
        AssetPruning.stitched(this.location, cir.getReturnValue());
    }
}
