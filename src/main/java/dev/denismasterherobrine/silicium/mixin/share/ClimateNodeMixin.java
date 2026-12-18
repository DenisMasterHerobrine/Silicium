package dev.denismasterherobrine.silicium.mixin.share;

import dev.denismasterherobrine.silicium.share.ValueSharing;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree$Node")
public abstract class ClimateNodeMixin {
    @Shadow
    @Final
    @Mutable
    protected Climate.Parameter[] parameterSpace;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$shareParameterSpace(CallbackInfo ci) {
        this.parameterSpace = ValueSharing.parameterSpace(this.parameterSpace);
    }
}
