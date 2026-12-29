package dev.denismasterherobrine.silicium.mixin.compat.zeta;

import dev.denismasterherobrine.silicium.compat.zeta.ZetaRecipeCrawl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.violetmoon.zeta.util.handler.RecipeCrawlHandler", remap = false)
public abstract class RecipeCrawlHandlerMixin {
    @Inject(method = "onTick", at = @At("RETURN"))
    private static void silicium$releaseDigest(CallbackInfo ci) {
        ZetaRecipeCrawl.afterTick();
    }
}
