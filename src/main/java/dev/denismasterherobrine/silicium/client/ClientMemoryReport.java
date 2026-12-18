package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.compat.fusion.FusionCompat;
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import dev.denismasterherobrine.silicium.report.MemorySnapshot;
import dev.denismasterherobrine.silicium.texture.ImageEviction;
import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;

final class ClientMemoryReport {
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private ClientMemoryReport() {
    }

    static void summary(StringBuilder out) {
        ImageEviction.Stats sprites = ImageEviction.stats();
        if (sprites.evictedImages() > 0 || sprites.restoredImages() > 0) {
            out.append(String.format(Locale.ROOT, "Textures: %d images compressed, %s -> %s (saves %s), %d restored on access%n",
                    sprites.evictedImages(), MemorySnapshot.mb(sprites.evictedRawBytes()), MemorySnapshot.mb(sprites.storedBytes()),
                    MemorySnapshot.mb(sprites.savedBytes()), sprites.restoredImages()));
        }
        ModelTrimmer.Result models = ModelTrimmer.lastResult();
        if (models != null) {
            out.append(String.format(Locale.ROOT, "Models: released %d parsed model files, %d parsed blockstate files, %d unbaked models, %d top-level unbaked models, %d bake cache entries; %d files reloaded on demand since%n",
                    models.modelResources(), models.blockStateFiles(), models.unbakedModels(), models.topLevelModels(),
                    models.bakedCacheEntries(), ModelTrimmer.lazyReloads()));
        }
        if (QuadDeduplicator.lastLookups() > 0) {
            out.append(String.format(Locale.ROOT, "Quads: %d added to models, %d unique, %d replaced by a shared identical quad%n",
                    QuadDeduplicator.lastLookups(), QuadDeduplicator.lastUnique(), QuadDeduplicator.lastShared()));
        }
        if (FusionCompat.lastSummary() != null) {
            out.append("Fusion models: ").append(FusionCompat.lastSummary()).append('\n');
        }
        QuadCompression.Stats vertices = QuadCompression.lastStats();
        if (vertices != null) {
            out.append(String.format(Locale.ROOT, "Quad vertex data: %d quads compressed into %s (saves %s), %d unpacked on access since%n",
                    vertices.quads(), MemorySnapshot.mb(vertices.slabBytes()), MemorySnapshot.mb(vertices.savedBytes()),
                    QuadCompression.restored()));
        }
    }

    static void sections(StringBuilder out) {
        appendTextures(out);
        appendModels(out);
    }

    private static void appendTextures(StringBuilder out) {
        Map<String, long[]> byNamespace = new TreeMap<>();
        out.append("== Texture atlases ==\n");
        for (SpriteCompression.AtlasStats atlas : SpriteCompression.atlases().values()) {
            out.append(String.format(Locale.ROOT, "%-48s %5dx%-5d sprite data %s%n", atlas.atlas(), atlas.width(), atlas.height(),
                    MemorySnapshot.mb(atlas.rawBytes())));
            atlas.namespaces().forEach((namespace, stats) -> {
                long[] row = byNamespace.computeIfAbsent(namespace, k -> new long[4]);
                row[0] += stats.sprites();
                row[1] += stats.rawBytes();
                row[2] += stats.evictedRawBytes();
                row[3] += stats.storedBytes();
            });
        }
        List<Map.Entry<String, long[]>> rows = new ArrayList<>(byNamespace.entrySet());
        rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> e.getValue()[1]).reversed());
        out.append("\n== Texture memory by mod (sprite pixels incl. mipmaps, native memory) ==\n");
        out.append(String.format(Locale.ROOT, "%-28s %8s %12s %12s%n", "namespace", "sprites", "vanilla", "with Silicium"));
        for (Map.Entry<String, long[]> row : rows) {
            long[] v = row.getValue();
            long now = v[1] - v[2] + v[3];
            out.append(String.format(Locale.ROOT, "%-28s %8d %12s %12s%n", row.getKey(), v[0], MemorySnapshot.mb(v[1]), MemorySnapshot.mb(now)));
        }
        out.append('\n');
    }

    private static void appendModels(StringBuilder out) {
        Map<ModelResourceLocation, BakedModel> models;
        try {
            models = Minecraft.getInstance().getModelManager().getModelBakery().getBakedTopLevelModels();
        } catch (RuntimeException e) {
            return;
        }
        Set<BakedModel> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<String, long[]> byNamespace = new TreeMap<>();
        RandomSource random = RandomSource.create(42L);
        for (Map.Entry<ModelResourceLocation, BakedModel> entry : models.entrySet()) {
            ResourceLocation id = entry.getKey().id();
            long[] row = byNamespace.computeIfAbsent(id.getNamespace(), k -> new long[4]);
            row[0]++;
            BakedModel model = entry.getValue();
            if (model == null || !seen.add(model)) {
                continue;
            }
            row[1]++;
            for (Direction side : SIDES) {
                try {
                    random.setSeed(42L);
                    List<BakedQuad> quads = model.getQuads(null, side, random, ModelData.EMPTY, null);
                    row[2] += quads.size();
                    for (BakedQuad quad : quads) {
                        row[3] += 40L + 16L + 4L * quad.getVertices().length;
                    }
                } catch (Throwable ignored) {
                    // Some models need real block data; their quads are not counted.
                }
            }
        }
        List<Map.Entry<String, long[]>> rows = new ArrayList<>(byNamespace.entrySet());
        rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> e.getValue()[3]).reversed());
        out.append("== Baked models by mod (static quads, estimated heap) ==\n");
        out.append(String.format(Locale.ROOT, "%-28s %10s %10s %10s %12s%n", "namespace", "locations", "unique", "quads", "est. size"));
        for (Map.Entry<String, long[]> row : rows) {
            long[] v = row.getValue();
            out.append(String.format(Locale.ROOT, "%-28s %10d %10d %10d %12s%n", row.getKey(), v[0], v[1], v[2], MemorySnapshot.mb(v[3])));
        }
        out.append('\n');
    }
}
