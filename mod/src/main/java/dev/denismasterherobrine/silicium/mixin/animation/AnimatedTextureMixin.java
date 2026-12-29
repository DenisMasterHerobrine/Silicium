package dev.denismasterherobrine.silicium.mixin.animation;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.denismasterherobrine.silicium.animation.AnimationShaders;
import dev.denismasterherobrine.silicium.animation.AnimationSheet;
import dev.denismasterherobrine.silicium.client.Game;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.function.Supplier;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//? if >=26.3 {
/*import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
*///?} else {
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
//?}
//? if >=26.2 <26.3 {
/*import com.mojang.blaze3d.GpuFormat;
*///?}
//? if <26.2 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
//?}
//? if >=26.1 {
/*import it.unimi.dsi.fastutil.ints.IntList;
*///?} else {
import java.util.stream.IntStream;
//?}

// The game makes a texture for every frame. Its loop stays: it gets the same texture every time, and writes each frame to a place of its own.
@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$AnimatedTexture")
public abstract class AnimatedTextureMixin {
    @Shadow
    @Final
    private boolean interpolateFrames;

    //? if >=26.1 {
    /*@Shadow
    public abstract IntList getUniqueFrames();
    *///?} else {
    @Shadow
    public abstract IntStream getUniqueFrames();
    //?}

    //? if >=26.3 {
    /*@WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"))
    private GpuTexture silicium$sheet(GpuDevice device, Supplier<String> label, int usage, GpuFormat format, int width, int height, int layers, int levels,
                                      Operation<GpuTexture> original, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} elif >=26.2 {
    /*@WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/blaze3d/GpuFormat;IIII)Lcom/mojang/blaze3d/textures/GpuTexture;"))
    private GpuTexture silicium$sheet(GpuDevice device, Supplier<String> label, int usage, GpuFormat format, int width, int height, int layers, int levels,
                                      Operation<GpuTexture> original, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} else {
    @WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/blaze3d/textures/TextureFormat;IIII)Lcom/mojang/blaze3d/textures/GpuTexture;"))
    private GpuTexture silicium$sheet(GpuDevice device, Supplier<String> label, int usage, TextureFormat format, int width, int height, int layers, int levels,
                                      Operation<GpuTexture> original, @Share("sheet") LocalRef<AnimationSheet> shared) {
    //?}
        AnimationSheet sheet = shared.get();
        if (sheet == null) {
            //? if >=26.1 {
            /*int frames = this.getUniqueFrames().size();
            *///?} else {
            int frames = (int) this.getUniqueFrames().count();
            //?}
            sheet = AnimationShaders.ready() ? AnimationSheet.plan(width, height, frames, this.interpolateFrames, levels, Game.maxTextureSize()) : null;
            if (sheet == null) {
                return original.call(device, label, usage, format, width, height, layers, levels);
            }
            sheet.setTexture(original.call(device, label, usage, format, sheet.width(), sheet.height(), layers, AnimationSheet.levels(width, height, levels)));
            shared.set(sheet);
        }
        return sheet.nextFrame();
    }

    //? if >=26.3 {
    /*@ModifyArg(method = "createAnimationState", index = 6, at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;copyBufferToTexture(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;IIIILcom/mojang/renderpearl/api/textures/GpuTexture;IIIIII)V"))
    private int silicium$column(GpuBufferSlice source, int sourceX, int sourceY, int sourceWidth, int sourceHeight, GpuTexture texture, int x, int y,
                                      int width, int height, int level, int layer, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} elif >=26.2 {
    /*@ModifyArg(method = "createAnimationState", index = 6, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;copyBufferToTexture(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;IIIILcom/mojang/blaze3d/textures/GpuTexture;IIIIII)V"))
    private int silicium$column(GpuBufferSlice source, int sourceX, int sourceY, int sourceWidth, int sourceHeight, GpuTexture texture, int x, int y,
                                      int width, int height, int level, int layer, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} else {
    @ModifyArg(method = "createAnimationState", index = 4, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIII)V"))
    private int silicium$column(GpuTexture texture, NativeImage image, int level, int layer, int x, int y, int width, int height, int sourceX, int sourceY,
                                      @Share("sheet") LocalRef<AnimationSheet> shared) {
    //?}
        AnimationSheet sheet = shared.get();
        return sheet == null ? x : x + sheet.x(level);
    }

    //? if >=26.3 {
    /*@ModifyArg(method = "createAnimationState", index = 7, at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;copyBufferToTexture(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;IIIILcom/mojang/renderpearl/api/textures/GpuTexture;IIIIII)V"))
    private int silicium$row(GpuBufferSlice source, int sourceX, int sourceY, int sourceWidth, int sourceHeight, GpuTexture texture, int x, int y,
                                      int width, int height, int level, int layer, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} elif >=26.2 {
    /*@ModifyArg(method = "createAnimationState", index = 7, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;copyBufferToTexture(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;IIIILcom/mojang/blaze3d/textures/GpuTexture;IIIIII)V"))
    private int silicium$row(GpuBufferSlice source, int sourceX, int sourceY, int sourceWidth, int sourceHeight, GpuTexture texture, int x, int y,
                                      int width, int height, int level, int layer, @Share("sheet") LocalRef<AnimationSheet> shared) {
    *///?} else {
    @ModifyArg(method = "createAnimationState", index = 5, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIII)V"))
    private int silicium$row(GpuTexture texture, NativeImage image, int level, int layer, int x, int y, int width, int height, int sourceX, int sourceY,
                                      @Share("sheet") LocalRef<AnimationSheet> shared) {
    //?}
        AnimationSheet sheet = shared.get();
        return sheet == null ? y : y + sheet.y(level);
    }

    //? if >=26.3 {
    /*@WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTextureView(Lcom/mojang/renderpearl/api/textures/GpuTexture;)Lcom/mojang/renderpearl/api/textures/GpuTextureView;"))
    *///?} else {
    @WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;createTextureView(Lcom/mojang/blaze3d/textures/GpuTexture;)Lcom/mojang/blaze3d/textures/GpuTextureView;"))
    //?}
    private GpuTextureView silicium$oneView(GpuDevice device, GpuTexture texture, Operation<GpuTextureView> original,
                                            @Share("sheet") LocalRef<AnimationSheet> shared) {
        AnimationSheet sheet = shared.get();
        if (sheet == null) {
            return original.call(device, texture);
        }
        if (sheet.view() == null) {
            sheet.setView(original.call(device, texture));
        }
        return sheet.view();
    }

    // One entry: closing the animation closes every texture in the map.
    @WrapOperation(method = "createAnimationState", at = @At(value = "INVOKE", remap = false,
            target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;put(ILjava/lang/Object;)Ljava/lang/Object;"))
    private Object silicium$oneEntry(Int2ObjectMap<Object> textures, int frame, Object view, Operation<Object> original,
                                     @Share("sheet") LocalRef<AnimationSheet> shared) {
        AnimationSheet sheet = shared.get();
        if (sheet == null) {
            return original.call(textures, frame, view);
        }
        if (sheet.add(frame)) {
            textures.defaultReturnValue(view);
            original.call(textures, frame, view);
        }
        return null;
    }

    @Inject(method = "createAnimationState", at = @At("RETURN"))
    private void silicium$handOver(GpuBufferSlice uniforms, int size, CallbackInfoReturnable<SpriteContents.AnimationState> cir,
                                   @Share("sheet") LocalRef<AnimationSheet> shared) {
        AnimationSheet sheet = shared.get();
        if (sheet != null) {
            ((AnimationSheet.Holder) cir.getReturnValue()).silicium$setSheet(sheet);
        }
    }
}
