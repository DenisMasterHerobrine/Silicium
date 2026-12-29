package dev.denismasterherobrine.silicium.vertex;

public interface CompressedQuad {
    int[] silicium$rawVertices();

    void silicium$setRawVertices(int[] vertices);

    QuadSlab silicium$slab();

    int silicium$offset();

    void silicium$setPacked(QuadSlab slab, int offset);
}
