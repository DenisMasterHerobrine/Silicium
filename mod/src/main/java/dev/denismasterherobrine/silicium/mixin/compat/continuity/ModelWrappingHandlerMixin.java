package dev.denismasterherobrine.silicium.mixin.compat.continuity;

import com.google.common.collect.ImmutableMap;
import dev.denismasterherobrine.silicium.compat.continuity.ContinuityStates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.pepperbell.continuity.client.resource.ModelWrappingHandler", remap = false)
public abstract class ModelWrappingHandlerMixin {
    @Inject(method = "createBlockStateModelIdMap()Lcom/google/common/collect/ImmutableMap;", at = @At("HEAD"), cancellable = true, require = 0)
    private static void silicium$noMap(CallbackInfoReturnable<ImmutableMap<?, ?>> cir) {
        if (ContinuityStates.replacesMap()) {
            cir.setReturnValue(ImmutableMap.of());
        }
    }

    @Redirect(method = "wrap", at = @At(value = "INVOKE", target = "Lcom/google/common/collect/ImmutableMap;get(Ljava/lang/Object;)Ljava/lang/Object;"), require = 0)
    private Object silicium$find(ImmutableMap<?, ?> map, Object location) {
        return map.isEmpty() ? ContinuityStates.find(location) : map.get(location);
    }
}
