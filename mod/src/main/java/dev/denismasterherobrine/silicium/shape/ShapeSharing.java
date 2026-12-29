package dev.denismasterherobrine.silicium.shape;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.BitSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ShapeSharing {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final LongAdder SEEN = new LongAdder();
    private static final LongAdder SHARED = new LongAdder();
    // Null once the game has loaded.
    private static volatile Map<Key, VoxelShape> table = new ConcurrentHashMap<>();

    private ShapeSharing() {
    }

    // Runs for every shape made while loading, tens of millions in a large pack, on all threads that fill block state caches: no lock here.
    public static VoxelShape share(VoxelShape shape) {
        Map<Key, VoxelShape> known = table;
        if (known == null || shape == null || shape == Shapes.block() || shape == Shapes.empty()) {
            return shape;
        }
        Class<?> type = shape.getClass();
        if (type != CubeVoxelShape.class && type != ArrayVoxelShape.class) {
            return shape;
        }
        DiscreteVoxelShape cells = ((VoxelShapeAccess) shape).silicium$shape();
        if (cells.getClass() != BitSetDiscreteVoxelShape.class) {
            return shape;
        }
        FeatureManager.Status status = FeatureManager.peek(Feature.SHAPE_SHARING);
        if (status != null && !status.enabled()) {
            return shape;
        }
        SEEN.increment();
        Key key = new Key(shape, cells);
        VoxelShape existing = known.get(key);
        if (existing == null) {
            existing = known.putIfAbsent(key, shape);
            if (existing == null) {
                return shape;
            }
        }
        SHARED.increment();
        return existing;
    }

    public static void end() {
        Map<Key, VoxelShape> known = table;
        if (known == null) {
            return;
        }
        table = null;
        if (SEEN.sum() > 0) {
            LOGGER.info("[Silicium] Shape sharing: {} shapes created while loading, {} distinct, {} replaced by a shared identical one",
                    SEEN.sum(), known.size(), SHARED.sum());
        }
    }

    public static long shared() {
        return SHARED.sum();
    }

    private static final class Key {
        private static final Direction.Axis[] AXES = Direction.Axis.values();
        private final VoxelShape shape;
        private final DiscreteVoxelShape cells;
        private final BitSet full;
        private final int hash;

        Key(VoxelShape shape, DiscreteVoxelShape cells) {
            this.shape = shape;
            this.cells = cells;
            this.full = ((BitSetShapeAccess) cells).silicium$full();
            int h = this.full.hashCode();
            h = 31 * h + cells.getXSize();
            h = 31 * h + cells.getYSize();
            h = 31 * h + cells.getZSize();
            // The coordinates of the other class follow from its size.
            if (shape.getClass() == ArrayVoxelShape.class) {
                for (Direction.Axis axis : AXES) {
                    DoubleList coords = ((VoxelShapeAccess) shape).silicium$coords(axis);
                    for (int i = 0, n = coords.size(); i < n; i++) {
                        h = 31 * h + Double.hashCode(coords.getDouble(i));
                    }
                }
            }
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key other) || other.hash != this.hash) {
                return false;
            }
            VoxelShape a = this.shape;
            VoxelShape b = other.shape;
            if (a == b) {
                return true;
            }
            DiscreteVoxelShape ca = this.cells;
            DiscreteVoxelShape cb = other.cells;
            if (a.getClass() != b.getClass() || ca.getXSize() != cb.getXSize() || ca.getYSize() != cb.getYSize() || ca.getZSize() != cb.getZSize()
                    || !this.full.equals(other.full)) {
                return false;
            }
            for (Direction.Axis axis : AXES) {
                if (ca.firstFull(axis) != cb.firstFull(axis) || ca.lastFull(axis) != cb.lastFull(axis)) {
                    return false;
                }
            }
            return a.getClass() == CubeVoxelShape.class || sameCoords(a, b);
        }

        private static boolean sameCoords(VoxelShape a, VoxelShape b) {
            for (Direction.Axis axis : AXES) {
                DoubleList pa = ((VoxelShapeAccess) a).silicium$coords(axis);
                DoubleList pb = ((VoxelShapeAccess) b).silicium$coords(axis);
                int n = pa.size();
                if (n != pb.size()) {
                    return false;
                }
                for (int i = 0; i < n; i++) {
                    if (Double.doubleToLongBits(pa.getDouble(i)) != Double.doubleToLongBits(pb.getDouble(i))) {
                        return false;
                    }
                }
            }
            return true;
        }
    }
}
