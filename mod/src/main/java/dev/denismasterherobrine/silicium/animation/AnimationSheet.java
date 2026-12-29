package dev.denismasterherobrine.silicium.animation;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
//? if >=26.3 {
/*import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
*///?} else {
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
//?}

// All frames of one animated sprite in one texture, below each other, in as many columns as it takes.
public final class AnimationSheet {
    // The vertex number of a draw carries the progress (10 bits) above the corner (3 bits), then two frame numbers.
    static final int PROGRESS_LIMIT = 1023 << 3;
    static final int FRAME_SHIFT = 13;
    static final int FRAME_BITS = 9;
    static final int FRAME_MASK = (1 << FRAME_BITS) - 1;
    // A sprite whose frames are blended needs both numbers, any other can use them as one.
    private static final int MAX_BLENDED = FRAME_MASK;
    private static final int MAX_FRAMES = (1 << 2 * FRAME_BITS) - 1;

    private static final LongAdder SHEETS = new LongAdder();
    private static final LongAdder FRAMES = new LongAdder();
    private static final LongAdder LEFT_ALONE = new LongAdder();

    public interface Holder {
        void silicium$setSheet(AnimationSheet sheet);
    }

    private final int frameWidth;
    private final int frameHeight;
    private final int rows;
    private final int[] frames;
    private GpuTexture texture;
    private GpuTextureView view;
    private int current = -1;
    private int known;

    private AnimationSheet(int frameWidth, int frameHeight, int rows, int frameCount) {
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
        this.rows = rows;
        this.frames = new int[frameCount];
    }

    // Null if the frames have to stay separate textures.
    public static AnimationSheet plan(int width, int height, int frameCount, boolean blended, int levels, int maxTextureSize) {
        int step = 1 << levels(width, height, levels) - 1;
        if (frameCount > 1 && frameCount <= (blended ? MAX_BLENDED : MAX_FRAMES) && width % step == 0 && height % step == 0 && height <= maxTextureSize) {
            int rows = Math.min(frameCount, maxTextureSize / height);
            int columns = (frameCount + rows - 1) / rows;
            if ((long) columns * width <= maxTextureSize) {
                SHEETS.increment();
                FRAMES.add(frameCount);
                return new AnimationSheet(width, height, rows, frameCount);
            }
        }
        LEFT_ALONE.increment();
        return null;
    }

    public int width() {
        return (this.frames.length + this.rows - 1) / this.rows * this.frameWidth;
    }

    public int height() {
        return this.rows * this.frameHeight;
    }

    public void setTexture(GpuTexture texture) {
        this.texture = texture;
    }

    // 1.21.11 asks for one level more than a sprite has. A level of width 0 would make a sheet incomplete.
    public static int levels(int width, int height, int asked) {
        return Math.min(asked, 32 - Integer.numberOfLeadingZeros(Math.min(width, height)));
    }

    public GpuTexture nextFrame() {
        this.current++;
        return this.texture;
    }

    // Where the frame being written goes.
    public int x(int level) {
        return this.current / this.rows * this.frameWidth >> level;
    }

    public int y(int level) {
        return this.current % this.rows * this.frameHeight >> level;
    }

    public GpuTextureView view() {
        return this.view;
    }

    public void setView(GpuTextureView view) {
        this.view = view;
    }

    // True for the first frame.
    public boolean add(int frame) {
        this.frames[this.known++] = frame;
        return this.known == 1;
    }

    // Adds a frame to the ones a draw has named already; 0 stands for none.
    public int name(int named, int frame) {
        int number = this.number(frame);
        return named == 0 ? number : named | number << FRAME_BITS;
    }

    private int number(int frame) {
        if (frame >= 0 && frame < this.known && this.frames[frame] == frame) {
            return frame + 1;
        }
        for (int i = 0; i < this.known; i++) {
            if (this.frames[i] == frame) {
                return i + 1;
            }
        }
        throw new IllegalStateException("no frame " + frame + " in " + Arrays.toString(this.frames));
    }

    public static int firstVertex(int vertex, int named) {
        return named == 0 ? vertex : Math.min(vertex, PROGRESS_LIMIT) | named << FRAME_SHIFT;
    }

    public static long sheets() {
        return SHEETS.sum();
    }

    public static long frames() {
        return FRAMES.sum();
    }

    // Totals since the start, reloads included.
    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("animationSheets", SHEETS.sum());
        result.put("animationSheetFrames", FRAMES.sum());
        result.put("animationFramesLeftAlone", LEFT_ALONE.sum());
    }
}
