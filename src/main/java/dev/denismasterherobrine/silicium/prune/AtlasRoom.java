package dev.denismasterherobrine.silicium.prune;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

final class AtlasRoom {
    private static final int ALWAYS = 2048;
    private static final int MIN_ROWS = 8;

    private AtlasRoom() {
    }

    static int height(Collection<SpriteContents> sprites, int width, int height, int mipLevel, int needed, int maxHeight) {
        int cell = cellSize(mipLevel);
        long columns = width / cell;
        if (columns <= 0) {
            return height;
        }
        long missing = needed + needed / 2 - Math.max(0, free(sprites, width, height, cell));
        if (missing <= 0) {
            return height;
        }
        long rows = Math.max(MIN_ROWS, (missing + columns - 1) / columns);
        long higher = (height + cell - 1L) / cell * cell + rows * cell;
        return (int) Math.max(height, Math.min(higher, maxHeight / cell * cell));
    }

    static int terrainHeight(Collection<SpriteContents> sprites, int width, int height, int mipLevel, int needed, int maxHeight) {
        return free(sprites, width, height, cellSize(mipLevel)) < needed && height <= maxHeight / 2 ? height * 2 : height;
    }

    private static long free(Collection<SpriteContents> sprites, int width, int height, int cell) {
        long free = (long) (width / cell) * (height / cell);
        for (SpriteContents sprite : sprites) {
            free -= cells(sprite.width(), sprite.height(), cell);
        }
        return free;
    }

    static int needed(Map<ResourceLocation, Resource> pruned, Collection<ResourceLocation> removed, boolean loadedBefore, int mipLevel) {
        if (loadedBefore) {
            return ALWAYS;
        }
        int cell = cellSize(mipLevel);
        List<Map.Entry<ResourceLocation, Resource>> candidates = pruned.entrySet().stream()
                .filter(entry -> !isFile(entry.getKey().getPath()) && !removed.contains(entry.getKey())).toList();
        long cells = candidates.parallelStream().mapToLong(entry -> cells(entry.getValue(), cell)).sum();
        return (int) Math.min(ALWAYS + cells, 1 << 20);
    }

    static boolean isFile(String path) {
        return path.startsWith("entity/") || path.startsWith("armor/");
    }

    private static long cells(Resource resource, int cell) {
        try (InputStream in = resource.open(); DataInputStream data = new DataInputStream(in)) {
            data.readLong();
            data.readLong();
            int width = data.readInt();
            int height = data.readInt();
            if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
                return 0;
            }
            if (height > width && height % width == 0 && resource.metadata().getSection(AnimationMetadataSection.SERIALIZER).isPresent()) {
                height = width;
            }
            return cells(width, height, cell);
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static long cells(int width, int height, int cell) {
        return (long) ((width + cell - 1) / cell) * ((height + cell - 1) / cell);
    }

    private static int cellSize(int mipLevel) {
        return Math.max(CellMap.MIN_CELL, 1 << mipLevel);
    }
}
