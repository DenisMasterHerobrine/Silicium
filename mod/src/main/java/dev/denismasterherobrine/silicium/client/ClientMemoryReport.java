package dev.denismasterherobrine.silicium.client;

//? if >=1.21.11 {
/*import dev.denismasterherobrine.silicium.animation.AnimationSheet;
*///?}
import dev.denismasterherobrine.silicium.report.MemorySnapshot;
import dev.denismasterherobrine.silicium.texture.ImageEviction;
import dev.denismasterherobrine.silicium.texture.SpriteCompression;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

final class ClientMemoryReport {
    private ClientMemoryReport() {
    }

    static void summary(StringBuilder out) {
        ImageEviction.Stats sprites = ImageEviction.stats();
        if (sprites.evictedImages() > 0 || sprites.restoredImages() > 0) {
            out.append(String.format(Locale.ROOT, "Textures: %d images compressed, %s -> %s (saves %s), %d restored on access%n",
                    sprites.evictedImages(), MemorySnapshot.mb(sprites.evictedRawBytes()), MemorySnapshot.mb(sprites.storedBytes()),
                    MemorySnapshot.mb(sprites.savedBytes()), sprites.restoredImages()));
        }
        //? if >=1.21.11 {
        /*if (AnimationSheet.sheets() > 0) {
            out.append(String.format(Locale.ROOT, "Animated textures: %d frames in %d textures since the start%n", AnimationSheet.frames(),
                    AnimationSheet.sheets()));
        }
        *///?}
        ModelFeatures.summary(out);
    }

    static void sections(StringBuilder out) {
        appendTextures(out);
        ModelFeatures.report(out);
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


}
