package dev.denismasterherobrine.silicium.quad;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import dev.denismasterherobrine.silicium.vertex.QuadVertices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class QuadDeduplicator {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private static volatile QuadTable active;
    private static volatile long lastLookups;
    private static volatile long lastShared;
    private static volatile int lastUnique;

    private QuadDeduplicator() {
    }

    public static BakedQuad canonical(BakedQuad quad) {
        QuadTable table = active;
        if (table == null || quad == null || quad.getClass() != BakedQuad.class) {
            return quad;
        }
        if (table.identity || FeatureManager.isRuntimeDisabled(Feature.BAKED_QUAD_DEDUP)) {
            table.collect(quad);
            return quad;
        }
        return table.intern(quad);
    }

    public static void begin() {
        int expected = lastUnique > 0 ? lastUnique : 1 << 19;
        // Loads BakedQuad: only then QuadStateCheckExtension knows the fields other mods added.
        String quadClass = BakedQuad.class.getName();
        boolean dedup = FeatureManager.isEnabled(Feature.BAKED_QUAD_DEDUP);
        if (dedup) {
            String problem = QuadSetters.verify();
            if (problem != null) {
                LOGGER.debug("[Silicium] Not sharing instances of {}", quadClass);
                FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, problem);
                dedup = false;
            }
        }
        boolean collect = FeatureManager.isEnabled(Feature.QUAD_COMPRESSION);
        if (collect) {
            QuadCompression.beginGeneration();
        }
        active = dedup || collect ? new QuadTable(expected, !dedup, collect) : null;
    }

    public static void end() {
        QuadTable table = active;
        active = null;
        if (table != null) {
            if (!table.identity) {
                lastLookups = table.lookups;
                lastShared = table.shared;
                lastUnique = table.size;
                LOGGER.info("[Silicium] Quad deduplication: {} quads added to models, {} unique, {} replaced by an identical shared quad",
                        table.lookups, table.size, table.shared);
            }
            if (FeatureManager.isEnabled(Feature.QUAD_COMPRESSION)) {
                QuadCompression.offer(table.chunks());
            }
        }
    }

    public static void verifyEnded() {
        if (active != null && Minecraft.getInstance().getOverlay() == null) {
            end();
            FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, "the end-of-reload hook did not run");
        }
    }

    public static long lastLookups() {
        return lastLookups;
    }

    public static long lastShared() {
        return lastShared;
    }

    public static int lastUnique() {
        return lastUnique;
    }

    private static final class QuadTable {
        private static final int SEGMENT_BITS = 15;
        private static final int SEGMENT = 1 << SEGMENT_BITS;
        private static final int SEGMENT_MASK = SEGMENT - 1;
        private static final int BATCH = 1 << 16;
        private static final int LAG = 1 << 15;

        final boolean identity;
        private BakedQuad[][] quads;
        private int[][] hashes;
        private int mask;
        int size;
        long lookups;
        long shared;
        private BakedQuad[][] log;
        private int logSize;
        private int compressedUpTo;
        private boolean compressWhileBaking;

        QuadTable(int expected, boolean identity, boolean compression) {
            this.identity = identity;
            allocate(Integer.highestOneBit(Math.max(SEGMENT, expected * 2 - 1)) << 1);
            if (compression) {
                this.log = new BakedQuad[16][];
                this.compressWhileBaking = MemoryGovernor.lowRamMode();
            }
        }

        private void logged(BakedQuad quad) {
            if (this.log == null) {
                return;
            }
            int chunk = this.logSize >>> SEGMENT_BITS;
            if (chunk == this.log.length) {
                this.log = Arrays.copyOf(this.log, chunk * 2);
            }
            if (this.log[chunk] == null) {
                this.log[chunk] = new BakedQuad[SEGMENT];
            }
            this.log[chunk][this.logSize & SEGMENT_MASK] = quad;
            this.logSize++;
            if (!this.compressWhileBaking && (this.logSize & SEGMENT_MASK) == 0) {
                this.compressWhileBaking = MemoryGovernor.lowRamMode();
            }
            if (this.compressWhileBaking && this.logSize - this.compressedUpTo >= LAG + BATCH) {
                int end = this.logSize - LAG;
                List<BakedQuad[]> batch = new ArrayList<>();
                for (int from = this.compressedUpTo; from < end; ) {
                    int to = Math.min(end, (from | SEGMENT_MASK) + 1);
                    batch.add(Arrays.copyOfRange(this.log[from >>> SEGMENT_BITS], from & SEGMENT_MASK, (to - 1 & SEGMENT_MASK) + 1));
                    from = to;
                }
                this.compressedUpTo = end;
                QuadCompression.compressNow(batch, "models being baked");
            }
        }

        private void allocate(int capacity) {
            this.quads = new BakedQuad[capacity >>> SEGMENT_BITS][SEGMENT];
            this.hashes = new int[capacity >>> SEGMENT_BITS][SEGMENT];
            this.mask = capacity - 1;
        }

        List<BakedQuad[]> chunks() {
            return Arrays.asList(this.quads);
        }

        synchronized void collect(BakedQuad quad) {
            int hash = System.identityHashCode(quad);
            int index = mix(hash) & this.mask;
            while (true) {
                BakedQuad existing = this.quads[index >>> SEGMENT_BITS][index & SEGMENT_MASK];
                if (existing == null) {
                    put(index, quad, hash);
                    return;
                }
                if (existing == quad) {
                    return;
                }
                index = (index + 1) & this.mask;
            }
        }

        synchronized BakedQuad intern(BakedQuad quad) {
            this.lookups++;
            int hash = hash(quad);
            int index = mix(hash) & this.mask;
            while (true) {
                BakedQuad existing = this.quads[index >>> SEGMENT_BITS][index & SEGMENT_MASK];
                if (existing == null) {
                    put(index, quad, hash);
                    return quad;
                }
                if (this.hashes[index >>> SEGMENT_BITS][index & SEGMENT_MASK] == hash && same(existing, quad)) {
                    if (existing != quad) {
                        this.shared++;
                    }
                    return existing;
                }
                index = (index + 1) & this.mask;
            }
        }

        private void put(int index, BakedQuad quad, int hash) {
            this.quads[index >>> SEGMENT_BITS][index & SEGMENT_MASK] = quad;
            this.hashes[index >>> SEGMENT_BITS][index & SEGMENT_MASK] = hash;
            if (++this.size * 2L > this.mask + 1L) {
                grow();
            }
            logged(quad);
        }

        private void grow() {
            BakedQuad[][] oldQuads = this.quads;
            int[][] oldHashes = this.hashes;
            allocate((this.mask + 1) * 2);
            for (int s = 0; s < oldQuads.length; s++) {
                BakedQuad[] segment = oldQuads[s];
                for (int i = 0; i < SEGMENT; i++) {
                    if (segment[i] != null) {
                        int hash = oldHashes[s][i];
                        int index = mix(hash) & this.mask;
                        while (this.quads[index >>> SEGMENT_BITS][index & SEGMENT_MASK] != null) {
                            index = (index + 1) & this.mask;
                        }
                        this.quads[index >>> SEGMENT_BITS][index & SEGMENT_MASK] = segment[i];
                        this.hashes[index >>> SEGMENT_BITS][index & SEGMENT_MASK] = hash;
                    }
                }
                oldQuads[s] = null;
                oldHashes[s] = null;
            }
        }

        private static int mix(int hash) {
            return hash * 0x9E3779B9 ^ (hash >>> 16);
        }

        private static int hash(BakedQuad quad) {
            int hash = QuadVertices.contentHash(quad);
            hash = 31 * hash + quad.getTintIndex();
            Direction direction = quad.getDirection();
            hash = 31 * hash + (direction != null ? direction.ordinal() : -1);
            hash = 31 * hash + System.identityHashCode(quad.getSprite());
            hash = 31 * hash + (quad.isShade() ? 1 : 0);
            //? if >=1.21.2 {
            /*hash = 31 * hash + quad.getLightEmission();
            *///?}
            //? if !fabric {
            hash = 31 * hash + (quad.hasAmbientOcclusion() ? 1 : 0);
            //?}
            return 31 * hash + ((QuadState) quad).silicium$stateHash();
        }

        private static boolean same(BakedQuad a, BakedQuad b) {
            return a.getTintIndex() == b.getTintIndex()
                    && a.getDirection() == b.getDirection()
                    && a.getSprite() == b.getSprite()
                    && a.isShade() == b.isShade()
                    //? if >=1.21.2 {
                    /*&& a.getLightEmission() == b.getLightEmission()
                    *///?}
                    //? if !fabric {
                    && a.hasAmbientOcclusion() == b.hasAmbientOcclusion()
                    //?}
                    && ((QuadState) a).silicium$sameState(b)
                    && QuadVertices.sameContent(a, b);
        }
    }
}
