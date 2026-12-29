package dev.denismasterherobrine.silicium.mixin.compat.azurelibassets;

import dev.denismasterherobrine.silicium.compat.azurelib.AzureAssets;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = {"mod.azure.azurelib.rewrite.animation.cache.AzBakedAnimationCache",
        "mod.azure.azurelib.common.animation.cache.AzBakedAnimationCache",
        "mod.azure.azurelibarmor.common.animation.cache.AzBakedAnimationCache"})
public abstract class AzBakedAnimationCacheMixin {
    @Inject(method = "getNullable", at = @At("HEAD"), cancellable = true)
    private void silicium$lazy(ResourceLocation location, CallbackInfoReturnable<Object> cir) {
        Object lazy = AzureAssets.cached(this, location);
        if (lazy != null || AzureAssets.lazy(this)) {
            cir.setReturnValue(lazy);
        }
    }
}
