package dev.denismasterherobrine.silicium.mixin.share;

import dev.denismasterherobrine.silicium.share.ValueSharing;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Climate.ParameterPoint.class)
public abstract class ClimateParameterPointMixin {
    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 0)
    private Climate.Parameter silicium$share0(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }

    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 1)
    private Climate.Parameter silicium$share1(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }

    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 2)
    private Climate.Parameter silicium$share2(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }

    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 3)
    private Climate.Parameter silicium$share3(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }

    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 4)
    private Climate.Parameter silicium$share4(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }

    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Record;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 5)
    private Climate.Parameter silicium$share5(Climate.Parameter parameter) {
        return ValueSharing.parameter(parameter);
    }
}
