package dev.denismasterherobrine.silicium.mixin.compat.confluence;

import dev.denismasterherobrine.silicium.compat.confluence.SharedBiomes;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelChunkSection.class, priority = 2000)
public abstract class LevelChunkSectionBiomesMixin {
    @Inject(method = "<init>*", at = @At("TAIL"))
    private void silicium$shareNew(CallbackInfo ci) {
        SharedBiomes.backupSet(this);
    }

    @Inject(method = "fillBiomesFromNoise", at = @At("RETURN"))
    private void silicium$shareGenerated(CallbackInfo ci) {
        SharedBiomes.backupSet(this);
    }

    @ModifyVariable(method = "confluence$setBackupBiome(Lnet/minecraft/world/level/chunk/PalettedContainerRO;)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private PalettedContainerRO<?> silicium$shareRead(PalettedContainerRO<?> biomes) {
        return biomes != null ? SharedBiomes.share(biomes) : null;
    }
}
