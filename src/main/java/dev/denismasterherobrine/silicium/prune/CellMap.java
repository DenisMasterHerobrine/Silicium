package dev.denismasterherobrine.silicium.prune;

import java.util.Collection;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

final class CellMap {
    static final int MIN_CELL = 16;
    private final int cell;
    private final int columns;
    private final int rows;
    private final long[] used;
    private int free;

    CellMap(int width, int height, int mipLevel, Collection<TextureAtlasSprite> sprites) {
        this.cell = Math.max(MIN_CELL, 1 << mipLevel);
        this.columns = width / this.cell;
        this.rows = height / this.cell;
        this.used = new long[(this.columns * this.rows + 63) / 64];
        this.free = this.columns * this.rows;
        for (TextureAtlasSprite sprite : sprites) {
            this.mark(sprite.getX(), sprite.getY(), sprite.contents().width(), sprite.contents().height());
        }
    }

    private void mark(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int firstColumn = Math.max(0, x / this.cell);
        int firstRow = Math.max(0, y / this.cell);
        int lastColumn = Math.min(this.columns - 1, (x + width - 1) / this.cell);
        int lastRow = Math.min(this.rows - 1, (y + height - 1) / this.cell);
        for (int row = firstRow; row <= lastRow; row++) {
            for (int column = firstColumn; column <= lastColumn; column++) {
                int index = row * this.columns + column;
                long bit = 1L << (index & 63);
                if ((this.used[index >> 6] & bit) == 0) {
                    this.used[index >> 6] |= bit;
                    this.free--;
                }
            }
        }
    }

    private boolean isUsed(int column, int row) {
        int index = row * this.columns + column;
        return (this.used[index >> 6] & (1L << (index & 63))) != 0;
    }

    synchronized int[] allocate(int width, int height) {
        int wide = (width + this.cell - 1) / this.cell;
        int high = (height + this.cell - 1) / this.cell;
        if (wide <= 0 || high <= 0 || wide * high > this.free) {
            return null;
        }
        for (int row = 0; row + high <= this.rows; row++) {
            int column = 0;
            while (column + wide <= this.columns) {
                int blocked = this.blockedColumn(column, row, wide, high);
                if (blocked < 0) {
                    this.mark(column * this.cell, row * this.cell, wide * this.cell, high * this.cell);
                    return new int[]{column * this.cell, row * this.cell};
                }
                column = blocked + 1;
            }
        }
        return null;
    }

    private int blockedColumn(int column, int row, int wide, int high) {
        for (int c = column + wide - 1; c >= column; c--) {
            for (int r = row; r < row + high; r++) {
                if (this.isUsed(c, r)) {
                    return c;
                }
            }
        }
        return -1;
    }

    synchronized int freeCells() {
        return this.free;
    }

    int cells() {
        return this.columns * this.rows;
    }

    int cellSize() {
        return this.cell;
    }
}
