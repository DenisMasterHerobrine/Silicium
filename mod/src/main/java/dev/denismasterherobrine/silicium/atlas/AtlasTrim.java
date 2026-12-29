package dev.denismasterherobrine.silicium.atlas;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class AtlasTrim {
    private static final AtomicLong ATLASES = new AtomicLong();
    private static final AtomicLong TEXELS_SAVED = new AtomicLong();

    private AtlasTrim() {
    }

    public static <T extends Stitcher.Entry> int[] extent(List<Stitcher.Region<T>> storage, int mipLevel, int padding) {
        if (!FeatureManager.isEnabled(Feature.ATLAS_TRIM)) {
            return null;
        }
        int[] extent = {0, 0};
        int block = 1 << mipLevel;
        for (Stitcher.Region<T> region : storage) {
            //? if >=1.21.11 {
            /*// x and y are the corner of the sprite's area, which has the padding on all sides.
            region.walk((entry, x, y, around) -> {
                extent[0] = Math.max(extent[0], x + roundUp(entry.width() + 2 * padding, block));
                extent[1] = Math.max(extent[1], y + roundUp(entry.height() + 2 * padding, block));
            }, padding);
            *///?} else {
            region.walk((entry, x, y) -> {
                extent[0] = Math.max(extent[0], x + roundUp(entry.width(), block));
                extent[1] = Math.max(extent[1], y + roundUp(entry.height(), block));
            });
            //?}
        }
        return extent[0] > 0 && extent[1] > 0 ? extent : null;
    }

    public static int[] trimmed(int width, int usedWidth, int height, int usedHeight, int mipLevel) {
        int block = 1 << mipLevel;
        int newWidth = Math.min(width, roundUp(usedWidth, block));
        int newHeight = Math.min(height, roundUp(usedHeight, block));
        return new int[]{newWidth, newHeight};
    }

    public static int side(ResourceLocation atlas, int side) {
        return isTerrain(atlas) ? Mth.smallestEncompassingPowerOfTwo(side) : side;
    }

    public static boolean isTerrain(ResourceLocation atlas) {
        return TextureAtlas.LOCATION_BLOCKS.equals(atlas);
    }

    public static void record(int width, int height, int newWidth, int newHeight) {
        ATLASES.incrementAndGet();
        TEXELS_SAVED.addAndGet((long) width * height - (long) newWidth * newHeight);
    }

    private static int roundUp(int value, int block) {
        return (value + block - 1) / block * block;
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("atlasesTrimmed", ATLASES.get());
        result.put("atlasTexelsSaved", TEXELS_SAVED.get());
    }
}
