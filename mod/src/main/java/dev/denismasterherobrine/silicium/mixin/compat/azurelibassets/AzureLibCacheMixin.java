package dev.denismasterherobrine.silicium.mixin.compat.azurelibassets;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.compat.azurelib.AzureAssets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mod.azure.azurelib.common.internal.common.cache.AzureLibCache")
public abstract class AzureLibCacheMixin {
    @Inject(method = "loadResources", at = @At("HEAD"), cancellable = true)
    private static void silicium$listOnly(Executor executor, ResourceManager resources, String directory, Function<ResourceLocation, ?> loader,
                                          BiConsumer<ResourceLocation, ?> map, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> lazy = AzureAssets.loadLegacy(executor, resources, directory, loader);
        if (lazy != null) {
            cir.setReturnValue(lazy);
        }
    }

    @ModifyReturnValue(method = "getBakedAnimations", at = @At("RETURN"))
    private static Map<?, ?> silicium$animations(Map<?, ?> original) {
        return AzureAssets.animations(original);
    }

    @ModifyReturnValue(method = "getBakedModels", at = @At("RETURN"))
    private static Map<?, ?> silicium$models(Map<?, ?> original) {
        return AzureAssets.models(original);
    }
}
