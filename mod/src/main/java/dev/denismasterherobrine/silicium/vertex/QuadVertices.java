package dev.denismasterherobrine.silicium.vertex;

import dev.denismasterherobrine.silicium.report.CallerSampler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.block.model.BakedQuad;

public final class QuadVertices {
    private static final AtomicLong RESTORED = new AtomicLong();
    private static final Queue<BakedQuad> UNPACKED = new ConcurrentLinkedQueue<>();
    private static final ThreadLocal<int[][]> SCRATCH = ThreadLocal.withInitial(
            () -> new int[][] {new int[QuadCodec.INTS], new int[QuadCodec.INTS], new int[QuadCodec.INTS]});

    private QuadVertices() {
    }

    public static boolean isCompressed(BakedQuad quad) {
        return quad instanceof CompressedQuad compressed && compressed.silicium$rawVertices() == null
                && compressed.silicium$slab() != null;
    }

    public static int contentHash(BakedQuad quad) {
        int[][] scratch = SCRATCH.get();
        return Arrays.hashCode(peek(quad, scratch[0], scratch[2]));
    }

    public static boolean sameContent(BakedQuad a, BakedQuad b) {
        if (a == b) {
            return true;
        }
        int[][] scratch = SCRATCH.get();
        int[] first = peek(a, scratch[0], scratch[2]);
        int[] second = peek(b, scratch[1], scratch[2]);
        return first == second || Arrays.equals(first, second);
    }

    private static int[] peek(BakedQuad quad, int[] target, int[] values) {
        if (!(quad instanceof CompressedQuad compressed)) {
            return quad.getVertices();
        }
        int[] vertices = compressed.silicium$rawVertices();
        if (vertices != null) {
            return vertices;
        }
        synchronized (quad) {
            vertices = compressed.silicium$rawVertices();
            if (vertices != null) {
                return vertices;
            }
            QuadSlab slab = compressed.silicium$slab();
            if (slab == null) {
                return null;
            }
            QuadCodec.decodeInto(slab.data(), compressed.silicium$offset(), slab.dictionary(), values, target);
            return target;
        }
    }

    public static int[] vertices(BakedQuad quad) {
        if (!(quad instanceof CompressedQuad compressed)) {
            return quad.getVertices();
        }
        int[] vertices = compressed.silicium$rawVertices();
        return vertices != null ? vertices : restore(quad);
    }

    private static int[] restore(BakedQuad quad) {
        CompressedQuad compressed = (CompressedQuad) quad;
        synchronized (quad) {
            int[] vertices = compressed.silicium$rawVertices();
            if (vertices == null) {
                QuadSlab slab = compressed.silicium$slab();
                if (slab == null) {
                    return null;
                }
                vertices = QuadCodec.decode(slab.data(), compressed.silicium$offset(), slab.dictionary());
                compressed.silicium$setRawVertices(vertices);
                if ((RESTORED.incrementAndGet() & 4095) == 1) {
                    CallerSampler.record("compressed quad");
                }
                UNPACKED.add(quad);
            }
            return vertices;
        }
    }

    static boolean pack(BakedQuad quad, int[] expected, QuadSlab slab, int offset) {
        CompressedQuad compressed = (CompressedQuad) quad;
        synchronized (quad) {
            if (compressed.silicium$rawVertices() != expected) {
                return false;
            }
            compressed.silicium$setPacked(slab, offset);
            compressed.silicium$setRawVertices(null);
            return true;
        }
    }

    static boolean repack(BakedQuad quad) {
        CompressedQuad compressed = (CompressedQuad) quad;
        int[][] scratch = SCRATCH.get();
        synchronized (quad) {
            int[] vertices = compressed.silicium$rawVertices();
            QuadSlab slab = compressed.silicium$slab();
            if (vertices == null || slab == null) {
                return false;
            }
            QuadCodec.decodeInto(slab.data(), compressed.silicium$offset(), slab.dictionary(), scratch[2], scratch[0]);
            if (!Arrays.equals(vertices, scratch[0])) {
                return false;
            }
            compressed.silicium$setRawVertices(null);
            return true;
        }
    }

    static long restored() {
        return RESTORED.get();
    }

    static List<BakedQuad> drainUnpacked() {
        List<BakedQuad> quads = new ArrayList<>();
        for (BakedQuad quad; (quad = UNPACKED.poll()) != null; ) {
            quads.add(quad);
        }
        return quads;
    }
}
