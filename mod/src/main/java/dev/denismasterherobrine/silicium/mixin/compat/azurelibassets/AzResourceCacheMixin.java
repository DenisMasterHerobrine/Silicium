package dev.denismasterherobrine.silicium.mixin.compat.azurelibassets;

import dev.denismasterherobrine.silicium.compat.azurelib.AzureAssets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = {"mod.azure.azurelib.rewrite.AzResourceCache", "mod.azure.azurelib.common.cache.AzResourceCache",
        "mod.azure.azurelibarmor.common.cache.AzResourceCache"}, remap = false)
public abstract class AzResourceCacheMixin {
    @Shadow(remap = false)
    @Final
    public static Set<String> EXCLUDED_NAMESPACES;

    // Up to 3.1.18
    @Inject(method = "loadResources(Ljava/util/concurrent/Executor;Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/lang/String;"
            + "Ljava/util/function/Function;Ljava/util/function/BiConsumer;)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"), cancellable = true)
    private void silicium$listOnly(Executor executor, ResourceManager resources, String directory, Function<ResourceLocation, ?> loader,
                                   BiConsumer<ResourceLocation, ?> map, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> lazy = AzureAssets.loadRewrite(this, executor, resources, directory, loader, EXCLUDED_NAMESPACES);
        if (lazy != null) {
            cir.setReturnValue(lazy);
        }
    }

    @Inject(method = "loadResources(Ljava/util/concurrent/Executor;Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/lang/String;"
            + "Ljava/util/function/Function;)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"), cancellable = true)
    private void silicium$lazyMap(Executor executor, ResourceManager resources, String directory, Function<ResourceLocation, ?> loader,
                                  CallbackInfoReturnable<CompletableFuture<Map<ResourceLocation, Object>>> cir) {
        CompletableFuture<Map<ResourceLocation, Object>> lazy = AzureAssets.loadMap(this, executor, resources, directory, loader, EXCLUDED_NAMESPACES);
        if (lazy != null) {
            cir.setReturnValue(lazy);
        }
    }
}
