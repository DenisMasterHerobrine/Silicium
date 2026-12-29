package dev.denismasterherobrine.silicium.mixin.animation;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.denismasterherobrine.silicium.animation.AnimationSheet;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Without a sheet (mods make states of their own) nothing changes.
@Mixin(SpriteContents.AnimationState.class)
public abstract class AnimationStateMixin implements AnimationSheet.Holder {
    @Unique
    private AnimationSheet silicium$sheet;

    @Override
    public void silicium$setSheet(AnimationSheet sheet) {
        this.silicium$sheet = sheet;
    }

    // The frames are looked up in the order the shader has them: the one shown, then the one it turns into.
    @WrapOperation(method = "drawToAtlas", at = @At(value = "INVOKE", remap = false,
            target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;get(I)Ljava/lang/Object;"))
    private Object silicium$nameFrame(Int2ObjectMap<Object> textures, int frame, Operation<Object> original, @Share("named") LocalIntRef named) {
        if (this.silicium$sheet != null) {
            named.set(this.silicium$sheet.name(named.get(), frame));
        }
        return original.call(textures, frame);
    }

    //? if >=26.3 {
    /*@ModifyArg(method = "drawToAtlas", index = 2, at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"))
    *///?} elif >=26.2 {
    /*@ModifyArg(method = "drawToAtlas", index = 2, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(IIII)V"))
    *///?} else {
    @ModifyArg(method = "drawToAtlas", index = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(II)V"))
    //?}
    private int silicium$tellShader(int firstVertex, @Share("named") LocalIntRef named) {
        return AnimationSheet.firstVertex(firstVertex, named.get());
    }
}
