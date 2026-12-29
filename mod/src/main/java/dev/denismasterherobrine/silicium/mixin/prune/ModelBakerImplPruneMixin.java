package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.denismasterherobrine.silicium.prune.BakeContext;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.resources.model.ModelBakery$ModelBakerImpl")
public abstract class ModelBakerImplPruneMixin {
    @WrapOperation(method = "lambda$new$0", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/model/ModelBakery$TextureGetter;get("
                    + "Lnet/minecraft/client/resources/model/ModelResourceLocation;Lnet/minecraft/client/resources/model/Material;)"
                    + "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
    private static TextureAtlasSprite silicium$pruneContext(ModelBakery.TextureGetter getter, ModelResourceLocation model, Material material,
                                                            Operation<TextureAtlasSprite> original) {
        ModelResourceLocation outer = BakeContext.enter(model);
        try {
            return original.call(getter, model, material);
        } finally {
            BakeContext.exit(outer);
        }
    }
}
