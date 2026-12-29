package dev.denismasterherobrine.silicium.vertex;

import dev.denismasterherobrine.silicium.compat.ferritecore.FerriteCoreCompat;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.HeapRegions;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class QuadCompression {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int SLAB_BYTES = HeapRegions.compactArrayBytes(512 * 1024);
    public static final int CHUNK = 1 << 15;
    private static final int DICTIONARY_SAMPLE = 1 << 16;
    private static final int DICTIONARY_SIZE = 255;
    private static final int ARRAY_BYTES = 16 + QuadCodec.INTS * 4;

    private static final boolean SELF_TEST = Boolean.getBoolean("silicium.benchmark.selftest");
    private static final int SELF_TEST_STRIDE = 257;

    private static volatile List<BakedQuad[]> pending;
    private static volatile boolean probeChecked;
    private static volatile Stats lastStats;
    private static volatile List<Sample> selfTestSamples = List.of();
    private static long compressedWhileBaking;

    private record Sample(BakedQuad quad, int[] original) {
    }

    public record Stats(int quads, long storedBytes, long slabBytes, int skipped, long millis) {
        public long savedBytes() {
            return (long) this.quads * ARRAY_BYTES - this.slabBytes;
        }
    }

    private QuadCompression() {
    }

    public static void offer(List<BakedQuad[]> chunks) {
        pending = chunks;
    }

    public static void compressPending() {
        List<BakedQuad[]> chunks = pending;
        pending = null;
        if (chunks == null || chunks.isEmpty() || !FeatureManager.isEnabled(Feature.QUAD_COMPRESSION)) {
            return;
        }
        Background.execute(() -> compress(chunks, "the models", false));
    }

    public static void beginGeneration() {
        selfTestSamples = List.of();
        lastStats = null;
        compressedWhileBaking = 0;
    }

    public static void compressNow(List<BakedQuad[]> chunks, String source) {
        if (FeatureManager.isEnabled(Feature.QUAD_COMPRESSION)) {
            compress(chunks, source, true);
        }
    }

    public static void compressAdditional(Collection<BakedQuad> quads, String source) {
        if (!FeatureManager.isEnabled(Feature.QUAD_COMPRESSION)) {
            return;
        }
        List<BakedQuad[]> chunks = new ArrayList<>();
        BakedQuad[] chunk = new BakedQuad[CHUNK];
        int count = 0;
        for (BakedQuad quad : quads) {
            chunk[count++] = quad;
            if (count == CHUNK) {
                chunks.add(chunk);
                chunk = new BakedQuad[CHUNK];
                count = 0;
            }
        }
        if (count > 0) {
            chunks.add(Arrays.copyOf(chunk, count));
        }
        Background.execute(() -> compress(chunks, source, false));
    }

    private static boolean candidate(BakedQuad quad) {
        return quad != null && quad.getClass() == BakedQuad.class;
    }

    private static synchronized void compress(List<BakedQuad[]> chunks, String source, boolean whileBaking) {
        long candidates = 0;
        TextureAtlasSprite sprite = null;
        for (BakedQuad[] chunk : chunks) {
            for (BakedQuad quad : chunk) {
                if (candidate(quad) && ((CompressedQuad) quad).silicium$rawVertices() != null) {
                    candidates++;
                    if (sprite == null) {
                        sprite = quad.getSprite();
                    }
                }
            }
        }
        if (FeatureManager.isRuntimeDisabled(Feature.QUAD_COMPRESSION) || candidates == 0) {
            return;
        }
        String problem = VertexAccessExtension.problem();
        if (problem != null) {
            FeatureManager.disableAtRuntime(Feature.QUAD_COMPRESSION, problem);
            return;
        }
        if (!probeChecked) {
            String failure = probe(sprite);
            if (failure != null) {
                FeatureManager.disableAtRuntime(Feature.QUAD_COMPRESSION, failure);
                return;
            }
            probeChecked = true;
        }
        long start = System.nanoTime();
        Encoder encoder = new Encoder(dictionary(chunks), candidates);
        if (whileBaking) {
            encoder.packed = new ArrayList<>((int) candidates);
        }
        chunks:
        for (BakedQuad[] chunk : chunks) {
            for (BakedQuad quad : chunk) {
                if (FeatureManager.isRuntimeDisabled(Feature.QUAD_COMPRESSION)) {
                    break chunks;
                }
                if (candidate(quad)) {
                    encoder.add(quad);
                }
            }
        }
        if (encoder.failed > 0) {
            FeatureManager.disableAtRuntime(Feature.QUAD_COMPRESSION, encoder.failed + " quads did not survive an encoding round trip");
        }
        Stats stats = new Stats(encoder.count, encoder.stored, encoder.slabBytes, encoder.skipped,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        List<Sample> allSamples = new ArrayList<>(selfTestSamples);
        allSamples.addAll(encoder.samples);
        selfTestSamples = List.copyOf(allSamples);
        Stats previous = lastStats;
        lastStats = previous == null ? stats : new Stats(previous.quads() + stats.quads(), previous.storedBytes() + stats.storedBytes(),
                previous.slabBytes() + stats.slabBytes(), previous.skipped() + stats.skipped(), previous.millis() + stats.millis());
        String message = String.format(Locale.ROOT,
                "[Silicium] Compressed the vertex data of %d quads of %s in %d ms: %.1f MB -> %.1f MB (%.1f bytes per quad), %d left as they were%s",
                stats.quads(), source, stats.millis(), stats.quads() * (double) ARRAY_BYTES / (1 << 20), stats.slabBytes() / (double) (1 << 20),
                stats.quads() > 0 ? stats.storedBytes() / (double) stats.quads() : 0, stats.skipped(),
                !whileBaking && compressedWhileBaking > 0 ? " (" + compressedWhileBaking + " more while the models were baked)" : "");
        if (whileBaking) {
            compressedWhileBaking += encoder.count;
            FerriteCoreCompat.forget(encoder.packed);
            LOGGER.debug(message);
        } else if (encoder.count > 0 || compressedWhileBaking > 0) {
            LOGGER.info(message);
        }
    }

    private static final class Encoder {
        final QuadCodec.Dictionary dictionary;
        final int[] scratch = new int[QuadCodec.INTS];
        final byte[] indices = new byte[QuadCodec.INTS];
        final List<Sample> samples = new ArrayList<>();
        List<int[]> packed;
        byte[] data;
        QuadSlab slab;
        int pos;
        int count;
        int skipped;
        int failed;
        long stored;
        long slabBytes;

        Encoder(QuadCodec.Dictionary dictionary, long expected) {
            this.dictionary = dictionary;
            newSlab((int) Math.min(SLAB_BYTES, expected * QuadCodec.MAX_ENCODED + QuadCodec.MAX_ENCODED));
        }

        private void newSlab(int bytes) {
            this.data = new byte[bytes];
            this.slab = new QuadSlab(this.data, this.dictionary.values);
            this.slabBytes += bytes;
            this.pos = 0;
        }

        void add(BakedQuad quad) {
            CompressedQuad compressed = (CompressedQuad) quad;
            int[] vertices = compressed.silicium$rawVertices();
            if (vertices == null && compressed.silicium$slab() != null) {
                return;
            }
            if (vertices == null || vertices.length != QuadCodec.INTS || compressed.silicium$slab() != null) {
                this.skipped++;
                return;
            }
            if (this.pos + QuadCodec.MAX_ENCODED > this.data.length) {
                newSlab(SLAB_BYTES);
            }
            int end = QuadCodec.encode(vertices, this.dictionary, this.data, this.pos, this.scratch, this.indices);
            if (end < 0) {
                this.skipped++;
                return;
            }
            if (!Arrays.equals(vertices, QuadCodec.decode(this.data, this.pos, this.dictionary.values))) {
                this.failed++;
                return;
            }
            if (!QuadVertices.pack(quad, vertices, this.slab, this.pos)) {
                this.skipped++;
                return;
            }
            if (SELF_TEST && this.count % SELF_TEST_STRIDE == 0) {
                this.samples.add(new Sample(quad, vertices.clone()));
            }
            if (this.packed != null) {
                this.packed.add(vertices);
            }
            this.count++;
            this.stored += end - this.pos;
            this.pos = end;
        }
    }

    private static String probe(TextureAtlasSprite sprite) {
        int[] data = new int[QuadCodec.INTS];
        for (int v = 0; v < 4; v++) {
            boolean right = v == 1 || v == 2;
            boolean top = v >= 2;
            int base = v * 8;
            data[base] = Float.floatToRawIntBits(right ? 1.0F : 0.0F);
            data[base + 1] = Float.floatToRawIntBits(top ? 1.0F : 0.0F);
            data[base + 2] = Float.floatToRawIntBits(0.5F);
            data[base + 3] = -1;
            data[base + 4] = Float.floatToRawIntBits(right ? 0.25F : 0.125F);
            data[base + 5] = Float.floatToRawIntBits(top ? 0.25F : 0.125F);
            data[base + 6] = 0;
            data[base + 7] = 0x7F00;
        }
        BakedQuad quad;
        try {
            //? if >=1.21.2 {
            /*quad = new BakedQuad(data.clone(), -1, Direction.UP, sprite, true, 0);
            *///?} else {
            quad = new BakedQuad(data.clone(), -1, Direction.UP, sprite, true);
            //?}
        } catch (RuntimeException e) {
            return "could not create a probe quad: " + e;
        }
        int[] vertices = ((CompressedQuad) quad).silicium$rawVertices();
        QuadCodec.Dictionary dictionary = new QuadCodec.Dictionary(new int[] {0, -1});
        byte[] slab = new byte[QuadCodec.MAX_ENCODED * 2];
        if (QuadCodec.encode(vertices, dictionary, slab, 0, new int[QuadCodec.INTS], new byte[QuadCodec.INTS]) < 0
                || !QuadVertices.pack(quad, vertices, new QuadSlab(slab, dictionary.values), 0)) {
            return "the probe quad could not be compressed";
        }
        int[] read = quad.getVertices();
        if (read == null || !Arrays.equals(read, data)) {
            return "BakedQuad.getVertices() does not unpack compressed quads (another mod may have replaced it)";
        }
        return null;
    }

    private static QuadCodec.Dictionary dictionary(List<BakedQuad[]> chunks) {
        Int2IntOpenHashMap counts = new Int2IntOpenHashMap();
        long slots = 0;
        for (BakedQuad[] chunk : chunks) {
            slots += chunk.length;
        }
        long step = Math.max(1, slots / DICTIONARY_SAMPLE);
        long slot = 0;
        for (BakedQuad[] chunk : chunks) {
            for (BakedQuad quad : chunk) {
                if (slot++ % step == 0 && candidate(quad)) {
                    countValues(((CompressedQuad) quad).silicium$rawVertices(), counts);
                }
            }
        }
        int[] values = counts.int2IntEntrySet().stream()
                .filter(entry -> entry.getIntValue() > 1)
                .sorted((a, b) -> Integer.compare(b.getIntValue(), a.getIntValue()))
                .limit(DICTIONARY_SIZE)
                .mapToInt(Int2IntMap.Entry::getIntKey)
                .toArray();
        return new QuadCodec.Dictionary(values);
    }

    private static void countValues(int[] vertices, Int2IntOpenHashMap counts) {
        if (vertices == null) {
            return;
        }
        for (int j = 0; j < vertices.length; j++) {
            int value = vertices[j];
            boolean seen = false;
            for (int k = 0; k < j; k++) {
                if (vertices[k] == value) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                counts.addTo(value, 1);
            }
        }
    }

    public static int repackRestored() {
        List<BakedQuad> quads = QuadVertices.drainUnpacked();
        if (quads.isEmpty() || FeatureManager.isRuntimeDisabled(Feature.QUAD_COMPRESSION)) {
            return 0;
        }
        int repacked = 0;
        for (BakedQuad quad : quads) {
            if (QuadVertices.repack(quad)) {
                repacked++;
            }
        }
        if (repacked > 0) {
            LOGGER.info("[Silicium] Compressed {} quads again that were unpacked since", repacked);
        }
        return repacked;
    }

    public static Stats lastStats() {
        return lastStats;
    }

    private static void describeMismatch(Sample sample, int[] current) {
        BakedQuad quad = sample.quad();
        CompressedQuad compressed = (CompressedQuad) quad;
        StringBuilder diff = new StringBuilder();
        int[] original = sample.original();
        for (int i = 0; current != null && i < Math.min(current.length, original.length); i++) {
            if (current[i] != original[i]) {
                diff.append(String.format(Locale.ROOT, " [%d] %08x->%08x", i, original[i], current[i]));
            }
        }
        boolean packedMatches = compressed.silicium$slab() != null && Arrays.equals(original,
                QuadCodec.decode(compressed.silicium$slab().data(), compressed.silicium$offset(), compressed.silicium$slab().dictionary()));
        LOGGER.warn("[Silicium] Self-test: quad {} (sprite {}, direction {}) differs from its data when compressed:{}{}; "
                        + "compressed copy {} the original",
                Integer.toHexString(System.identityHashCode(quad)), quad.getSprite() != null ? quad.getSprite().contents().name() : null,
                quad.getDirection(), current == null ? " no data" : "", diff, packedMatches ? "still matches" : "does not match");
    }

    public static List<String> selfTest() {
        List<Sample> samples = selfTestSamples;
        if (samples.isEmpty()) {
            return List.of("quad compression: nothing to check");
        }
        int mismatches = 0;
        int repacked = 0;
        for (Sample sample : samples) {
            int[] current = sample.quad().getVertices();
            if (!Arrays.equals(current, sample.original())) {
                if (++mismatches <= 3) {
                    describeMismatch(sample, current);
                }
            } else if (QuadVertices.repack(sample.quad())) {
                repacked++;
            }
        }
        return List.of(String.format(Locale.ROOT, "quad compression: %d sampled quads read back, %d mismatches, %d compressed again",
                samples.size(), mismatches, repacked));
    }

    public static long restored() {
        return QuadVertices.restored();
    }

    public static void addFigures(Map<String, Object> result) {
        Stats stats = lastStats;
        result.put("quadsCompressed", stats != null ? stats.quads() : 0);
        result.put("quadsCompressedBytes", stats != null ? stats.slabBytes() : 0);
        result.put("quadsCompressionSavedBytes", stats != null ? stats.savedBytes() : 0);
        result.put("quadsUnpacked", QuadVertices.restored());
    }
}
