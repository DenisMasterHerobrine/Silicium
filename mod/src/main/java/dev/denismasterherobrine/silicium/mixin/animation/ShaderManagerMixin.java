package dev.denismasterherobrine.silicium.mixin.animation;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.animation.AnimationShaders;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
//? if >=26.3 {
/*import com.mojang.renderpearl.api.pipeline.ShaderType;
*///?} else {
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
//?}

//? if >=26.3 {
/*@Mixin(ShaderManager.Configs.class)
*///?} else {
@Mixin(ShaderManager.class)
//?}
public abstract class ShaderManagerMixin {
    @ModifyReturnValue(method = "getShader", at = @At("RETURN"))
    private String silicium$sheets(String source, ResourceLocation id, ShaderType type) {
        return AnimationShaders.compiling(id.getNamespace(), id.getPath(), source);
    }

    //? if <26.3 {
    @ModifyArg(method = "apply(Lnet/minecraft/client/renderer/ShaderManager$Configs;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            index = 1, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;precompilePipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/blaze3d/shaders/ShaderSource;)Lcom/mojang/blaze3d/pipeline/CompiledRenderPipeline;"))
    private ShaderSource silicium$sheetsAtReload(ShaderSource source) {
        return (id, type) -> AnimationShaders.compiling(id.getNamespace(), id.getPath(), source.get(id, type));
    }
    //?}
}
