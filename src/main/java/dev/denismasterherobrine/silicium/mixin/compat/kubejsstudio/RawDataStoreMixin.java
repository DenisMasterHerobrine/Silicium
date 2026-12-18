package dev.denismasterherobrine.silicium.mixin.compat.kubejsstudio;

import com.google.gson.JsonElement;
import dev.denismasterherobrine.silicium.compat.kubejsstudio.PackedJson;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.tysontheember.kubejsstudio.core.introspect.RawDataStore", remap = false)
public abstract class RawDataStoreMixin {
    @Inject(method = "copy(Ljava/util/Map;)Ljava/util/Map;", at = @At("HEAD"), cancellable = true, require = 0)
    private static void silicium$pack(Map<ResourceLocation, JsonElement> map, CallbackInfoReturnable<Map<ResourceLocation, JsonElement>> cir) {
        if (!FeatureManager.isEnabled(Feature.KUBEJSSTUDIO_COMPAT)) {
            return;
        }
        try {
            cir.setReturnValue(PackedJson.of(map));
        } catch (RuntimeException e) {
            LoggerFactory.getLogger("Silicium").warn("[Silicium] Could not pack KubeJS Studio's recipe data", e);
        }
    }
}
