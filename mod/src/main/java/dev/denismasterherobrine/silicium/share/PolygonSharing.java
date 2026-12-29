package dev.denismasterherobrine.silicium.share;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.client.model.geom.ModelPart;

// Faces of entity models. The cube keeps its own array of them: mods replace faces in it.
public final class PolygonSharing {
    private static final Map<Key, ModelPart.Polygon> KNOWN = new ConcurrentHashMap<>();
    private static final LongAdder SEEN = new LongAdder();
    private static final LongAdder SHARED = new LongAdder();

    private record Key(ModelPart.Polygon polygon, int hash) {
        Key(ModelPart.Polygon polygon) {
            this(polygon, hash(polygon));
        }

        private static int hash(ModelPart.Polygon polygon) {
            int hash = polygon.normal().hashCode();
            for (ModelPart.Vertex vertex : polygon.vertices()) {
                hash = hash * 31 + vertex.hashCode();
            }
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key key) || key.hash != this.hash || !key.polygon.normal().equals(this.polygon.normal())) {
                return false;
            }
            ModelPart.Vertex[] mine = this.polygon.vertices();
            ModelPart.Vertex[] others = key.polygon.vertices();
            if (mine.length != others.length) {
                return false;
            }
            for (int i = 0; i < mine.length; i++) {
                if (!mine[i].equals(others[i])) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private PolygonSharing() {
    }

    public static void share(ModelPart.Polygon[] polygons) {
        for (int i = 0; i < polygons.length; i++) {
            ModelPart.Polygon polygon = polygons[i];
            // Not a plain one: some mod's own idea of a face.
            if (polygon == null || polygon.vertices() == null || polygon.normal() == null) {
                continue;
            }
            SEEN.increment();
            ModelPart.Polygon known = KNOWN.putIfAbsent(new Key(polygon), polygon);
            if (known != null) {
                polygons[i] = known;
                SHARED.increment();
            }
        }
    }

    // After loading. Models baked later share with each other.
    public static void forget() {
        KNOWN.clear();
    }

    // Totals since the start.
    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("entityModelFaces", SEEN.sum());
        result.put("entityModelFacesShared", SHARED.sum());
    }
}
