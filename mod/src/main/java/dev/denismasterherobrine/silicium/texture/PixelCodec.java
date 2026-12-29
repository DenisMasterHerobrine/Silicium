package dev.denismasterherobrine.silicium.texture;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.lwjgl.system.MemoryUtil;

final class PixelCodec {
    private static final ThreadLocal<Deflater> DEFLATER = ThreadLocal.withInitial(() -> new Deflater(Deflater.BEST_SPEED, true));
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final ThreadLocal<byte[]> BUFFER = ThreadLocal.withInitial(() -> new byte[BUFFER_BYTES]);

    private PixelCodec() {
    }

    static CompressedPixels compress(long address, int size, int maxStored) {
        try {
            Deflater deflater = DEFLATER.get();
            deflater.reset();
            deflater.setInput(MemoryUtil.memByteBuffer(address, size));
            deflater.finish();
            byte[] out = BUFFER.get();
            int length = 0;
            while (!deflater.finished()) {
                if (length == out.length) {
                    if (out.length >= maxStored) {
                        return null;
                    }
                    out = Arrays.copyOf(out, Math.min(maxStored + 1, out.length * 2));
                    BUFFER.set(out);
                }
                length += deflater.deflate(out, length, out.length - length);
                if (length > maxStored) {
                    return null;
                }
            }
            // The JDK documents that inflating "nowrap" streams may need one extra input byte.
            return new CompressedPixels(Arrays.copyOf(out, length + 1), size);
        } finally {
            if (BUFFER.get().length > 4 * BUFFER_BYTES) {
                BUFFER.remove();
            }
        }
    }

    static void decompress(CompressedPixels pixels, long address, int size) {
        if (pixels.rawSize() != size) {
            throw new IllegalStateException("Evicted image size mismatch: " + pixels.rawSize() + " != " + size);
        }
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(pixels.data());
            ByteBuffer target = MemoryUtil.memByteBuffer(address, size);
            while (target.hasRemaining()) {
                int n = inflater.inflate(target);
                if (n == 0 && (inflater.finished() || inflater.needsInput() || inflater.needsDictionary())) {
                    break;
                }
            }
            if (target.hasRemaining()) {
                throw new IllegalStateException("Corrupted evicted image data (" + target.remaining() + " bytes missing)");
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException("Corrupted evicted image data", e);
        } finally {
            inflater.end();
        }
    }
}
