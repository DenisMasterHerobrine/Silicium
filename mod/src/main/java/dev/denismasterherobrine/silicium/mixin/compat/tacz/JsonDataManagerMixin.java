package dev.denismasterherobrine.silicium.mixin.compat.tacz;

import dev.denismasterherobrine.silicium.compat.tacz.TaczFiles;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.tacz.guns.resource.manager.JsonDataManager", remap = false)
public abstract class JsonDataManagerMixin {
    @Inject(method = "getData(Lnet/minecraft/resources/ResourceLocation;)Ljava/lang/Object;", at = @At("RETURN"), cancellable = true, require = 0)
    private void silicium$readAgain(ResourceLocation id, CallbackInfoReturnable<Object> cir) {
        if (cir.getReturnValue() == null) {
            Object read = TaczFiles.missing(this, id);
            if (read != null) {
                cir.setReturnValue(read);
            }
        }
    }

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), require = 0)
    private void silicium$loading(Map<?, ?> files, ResourceManager resources, ProfilerFiller profiler, CallbackInfo ci) {
        TaczFiles.loading(this);
    }
}
