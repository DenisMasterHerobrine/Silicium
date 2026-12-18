package dev.denismasterherobrine.silicium.mixin.prune;

import dev.denismasterherobrine.silicium.prune.AssetPruning;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.sources.DirectoryLister;
import net.minecraft.client.renderer.texture.atlas.sources.SourceFilter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin({DirectoryLister.class, SourceFilter.class})
public abstract class DirectoryListerMixin {
    @ModifyVariable(method = "run", at = @At("HEAD"), argsOnly = true)
    private SpriteSource.Output silicium$pruneOutput(SpriteSource.Output output) {
        return AssetPruning.filterOutput(output);
    }
}
