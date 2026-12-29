package dev.denismasterherobrine.silicium.texture;

public interface SiliciumImage {
    long silicium$rawPixels();

    void silicium$setRawPixels(long pixels);

    long silicium$size();

    boolean silicium$useStbFree();

    int silicium$state();

    void silicium$setState(int state);

    CompressedPixels silicium$evicted();

    void silicium$setEvicted(CompressedPixels data);

    boolean silicium$nmemOwned();

    void silicium$setNmemOwned(boolean owned);
}
