package dev.denismasterherobrine.silicium.mixin.compat.ferritecore;

import dev.denismasterherobrine.silicium.compat.ferritecore.FerriteCoreCompat;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "malte0811.ferritecore.impl.Deduplicator")
public abstract class FerriteDeduplicatorMixin {
    @Inject(method = "deduplicate(Lnet/minecraft/client/renderer/block/model/BakedQuad;)V", at = @At("HEAD"), cancellable = true)
    private static void silicium$skipCompressed(BakedQuad quad, CallbackInfo ci) {
        if (FerriteCoreCompat.skip(quad)) {
            ci.cancel();
        }
    }
}
