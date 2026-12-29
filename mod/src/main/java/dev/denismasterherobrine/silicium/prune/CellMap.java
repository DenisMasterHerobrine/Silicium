package dev.denismasterherobrine.silicium.prune;

import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

final class CellMap {
    // Sprites with a border do not fall on multiples of 16.
    //? if >=1.21.11 {
    /*static final int MIN_CELL = 4;
    *///?} else {
    static final int MIN_CELL = 16;
    //?}
    private final int cell;
    private final int columns;
    private final int rows;
    private final BitSet used;
    private final Map<Long, Integer> firstRow = new HashMap<>();

    private CellMap(int width, int height, int mipLevel) {
        this.cell = Math.max(MIN_CELL, 1 << mipLevel);
        this.columns = width / this.cell;
        this.rows = height / this.cell;
        this.used = new BitSet(this.columns * this.rows);
    }

    static <T extends Stitcher.Entry> CellMap of(Stitcher<T> stitcher, int width, int height, int mipLevel) {
        CellMap map = new CellMap(width, height, mipLevel);
        //? if >=1.21.11 {
        /*stitcher.gatherSprites((sprite, x, y, padding) -> map.mark(x, y, sprite.width() + 2 * padding, sprite.height() + 2 * padding));
        *///?} else {
        stitcher.gatherSprites((sprite, x, y) -> map.mark(x, y, sprite.width(), sprite.height()));
        //?}
        return map;
    }

    CellMap(int width, int height, int mipLevel, int padding, Collection<TextureAtlasSprite> sprites) {
        this(width, height, mipLevel);
        for (TextureAtlasSprite sprite : sprites) {
            this.mark(sprite.getX(), sprite.getY(), sprite.contents().width() + 2 * padding, sprite.contents().height() + 2 * padding);
        }
    }

    private void mark(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int firstColumn = Math.max(0, x / this.cell);
        int endColumn = Math.min(this.columns, (x + width - 1) / this.cell + 1);
        int endRow = Math.min(this.rows, (y + height - 1) / this.cell + 1);
        for (int row = Math.max(0, y / this.cell); row < endRow && firstColumn < endColumn; row++) {
            this.used.set(row * this.columns + firstColumn, row * this.columns + endColumn);
        }
    }

    synchronized int[] allocate(int width, int height) {
        int wide = (width + this.cell - 1) / this.cell;
        int high = (height + this.cell - 1) / this.cell;
        if (wide <= 0 || high <= 0) {
            return null;
        }
        // Nothing is ever given back: rows that had no room for this size never get any.
        long size = (long) wide << 32 | high;
        for (int row = this.firstRow.getOrDefault(size, 0); row + high <= this.rows; row++) {
            int column = this.freeColumn(row, wide, high);
            if (column >= 0) {
                this.firstRow.put(size, row);
                this.mark(column * this.cell, row * this.cell, wide * this.cell, high * this.cell);
                return new int[]{column * this.cell, row * this.cell};
            }
        }
        this.firstRow.put(size, this.rows);
        return null;
    }

    private int freeColumn(int row, int wide, int high) {
        int column = this.used.nextClearBit(row * this.columns) - row * this.columns;
        while (column + wide <= this.columns) {
            int blocked = -1;
            for (int r = row; r < row + high; r++) {
                int taken = this.used.nextSetBit(r * this.columns + column) - r * this.columns;
                if (taken >= 0 && taken < column + wide) {
                    blocked = Math.max(blocked, taken);
                }
            }
            if (blocked < 0) {
                return column;
            }
            column = this.used.nextClearBit(row * this.columns + blocked + 1) - row * this.columns;
        }
        return -1;
    }

    synchronized int freeCells() {
        return this.cells() - this.used.cardinality();
    }

    int cells() {
        return this.columns * this.rows;
    }

    int cellSize() {
        return this.cell;
    }
}
