package dev.denismasterherobrine.silicium.mixin.compat.moreculling;

import dev.denismasterherobrine.silicium.compat.moreculling.MoreCullingShapes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockBehaviour.BlockStateBase.class, priority = 2000)
public abstract class BlockStateCullShapesMixin {
    @Inject(method = "moreculling$initShapeCache()V", at = @At("HEAD"), require = 0)
    private void silicium$unshare(CallbackInfo ci) {
        MoreCullingShapes.beforeInit(this);
    }

    @Inject(method = "moreculling$initShapeCache()V", at = @At("TAIL"), require = 0)
    private void silicium$share(CallbackInfo ci) {
        MoreCullingShapes.afterInit(this);
    }
}
