package dev.denismasterherobrine.silicium.mixin.compat.geckolibassets;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.compat.geckolib.GeckoAssets;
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
@Mixin(targets = "software.bernie.geckolib.cache.GeckoLibCache")
public abstract class GeckoLibCacheMixin {
    @Shadow
    @Final
    private static Set<String> EXCLUDED_NAMESPACES;

    @Inject(method = "loadResources", at = @At("HEAD"), cancellable = true)
    private static void silicium$listOnly(Executor executor, ResourceManager resources, String directory, Function<ResourceLocation, ?> loader,
                                          BiConsumer<ResourceLocation, ?> map, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> lazy = GeckoAssets.load(executor, resources, directory, loader, EXCLUDED_NAMESPACES);
        if (lazy != null) {
            cir.setReturnValue(lazy);
        }
    }

    @ModifyReturnValue(method = "getBakedAnimations", at = @At("RETURN"))
    private static Map<?, ?> silicium$animations(Map<?, ?> original) {
        return GeckoAssets.animations(original);
    }

    @ModifyReturnValue(method = "getBakedModels", at = @At("RETURN"))
    private static Map<?, ?> silicium$models(Map<?, ?> original) {
        return GeckoAssets.models(original);
    }
}
