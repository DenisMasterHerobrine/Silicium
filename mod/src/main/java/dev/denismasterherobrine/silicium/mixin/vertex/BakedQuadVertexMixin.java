package dev.denismasterherobrine.silicium.mixin.vertex;

import dev.denismasterherobrine.silicium.vertex.CompressedQuad;
import dev.denismasterherobrine.silicium.vertex.QuadSlab;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

// No field initializers: Mixin does not always copy them.
@Mixin(value = BakedQuad.class, priority = 2000)
public abstract class BakedQuadVertexMixin implements CompressedQuad {
    @Shadow
    @Final
    @Mutable
    protected int[] vertices;

    @Unique
    private QuadSlab silicium$slab;

    @Unique
    private int silicium$offset;

    @Override
    public int[] silicium$rawVertices() {
        return this.vertices;
    }

    @Override
    public void silicium$setRawVertices(int[] vertices) {
        this.vertices = vertices;
    }

    @Override
    public QuadSlab silicium$slab() {
        return this.silicium$slab;
    }

    @Override
    public int silicium$offset() {
        return this.silicium$offset;
    }

    @Override
    public void silicium$setPacked(QuadSlab slab, int offset) {
        this.silicium$slab = slab;
        this.silicium$offset = offset;
    }
}
