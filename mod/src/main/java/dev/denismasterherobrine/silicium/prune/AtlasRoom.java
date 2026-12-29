package dev.denismasterherobrine.silicium.prune;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// All areas in texels.
final class AtlasRoom {
    private static final long ALWAYS = 2048 * 256;
    private static final long LARGE = ALWAYS / 8;
    private static final long LARGE_FILE = 64 * 64;

    private AtlasRoom() {
    }

    // Free area says little, much of it is scraps: the textures are placed as they would be when they are asked for. Uses the map up.
    // reserve: nothing says these will be asked for. A power of two can only be doubled, which is too much for the last few of them.
    static int height(CellMap map, List<ImageSize> wanted, int width, int height, int padding, int maxHeight, boolean powerOfTwo, boolean reserve) {
        long all = 0;
        long missing = 0;
        int tallest = 0;
        List<ImageSize> largestFirst = new ArrayList<>(wanted);
        largestFirst.sort(Comparator.comparingLong((ImageSize size) -> area(size, padding)).reversed());
        for (ImageSize size : largestFirst) {
            all += area(size, padding);
            if (map.allocate(size.width() + 2 * padding, size.height() + 2 * padding) == null) {
                missing += area(size, padding);
                tallest = Math.max(tallest, size.height() + 2 * padding);
            }
        }
        if (missing == 0 || width <= 0) {
            return height;
        }
        if (powerOfTwo) {
            return height <= maxHeight / 2 && (!reserve || missing > all / 2) ? height * 2 : height;
        }
        int unit = Math.max(16, map.cellSize());
        long higher = roundUp(height, unit) + roundUp(Math.max(tallest, (missing + missing / 2 + width - 1) / width), unit);
        return (int) Math.max(height, Math.min(higher, maxHeight / unit * unit));
    }

    // Until a pack has been loaded once, all that could be asked for; from then on what is asked for is known, and this is for the rest.
    static List<ImageSize> wanted(Map<ResourceLocation, ImageSize> leftOut, Collection<ResourceLocation> removed, boolean loadedBefore, int padding) {
        List<ImageSize> wanted = new ArrayList<>();
        long always = ALWAYS;
        long files = ALWAYS / 4;
        for (Map.Entry<ResourceLocation, ImageSize> entry : leftOut.entrySet()) {
            ImageSize size = entry.getValue();
            long area = area(size, padding);
            if (size.width() == 0) {
                continue;
            }
            if (isFile(entry.getKey().getPath()) || removed.contains(entry.getKey())) {
                if (area <= files && area(size, 0) <= LARGE_FILE) {
                    wanted.add(size);
                    files -= area;
                }
            } else if (!loadedBefore) {
                wanted.add(size);
            } else if (area <= Math.min(always, LARGE)) {
                wanted.add(size);
                always -= area;
            }
        }
        return wanted;
    }

    // Nearly always bound as a file of its own, which needs no sprite.
    static boolean isFile(String path) {
        return path.startsWith("entity/") || path.startsWith("armor/");
    }

    private static long area(ImageSize size, int padding) {
        return (size.width() + 2L * padding) * (size.height() + 2L * padding);
    }

    private static long roundUp(long value, int unit) {
        return (value + unit - 1) / unit * unit;
    }
}
