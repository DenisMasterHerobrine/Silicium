package dev.denismasterherobrine.silicium.shape;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.HashMap;
import java.util.Map;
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
    private static Map<Key, VoxelShape> table = new HashMap<>();
    private static volatile boolean active = true;
    private static long seen;
    private static long shared;

    private ShapeSharing() {
    }

    public static VoxelShape share(VoxelShape shape) {
        if (!active || shape == null || shape == Shapes.block() || shape == Shapes.empty()) {
            return shape;
        }
        Class<?> type = shape.getClass();
        if (type != CubeVoxelShape.class && type != ArrayVoxelShape.class
                || ((VoxelShapeAccess) shape).silicium$shape().getClass() != BitSetDiscreteVoxelShape.class) {
            return shape;
        }
        FeatureManager.Status status = FeatureManager.peek(Feature.SHAPE_SHARING);
        if (status != null && !status.enabled()) {
            return shape;
        }
        Key key = new Key(shape);
        synchronized (ShapeSharing.class) {
            if (table == null) {
                return shape;
            }
            seen++;
            VoxelShape existing = table.putIfAbsent(key, shape);
            if (existing != null) {
                shared++;
                return existing;
            }
            return shape;
        }
    }

    public static void end() {
        if (!active) {
            return;
        }
        active = false;
        long distinct;
        synchronized (ShapeSharing.class) {
            distinct = table != null ? table.size() : 0;
            table = null;
        }
        if (seen > 0) {
            LOGGER.info("[Silicium] Shape sharing: {} shapes created while loading, {} distinct, {} replaced by a shared identical one",
                    seen, distinct, shared);
        }
    }

    public static long shared() {
        return shared;
    }

    private static final class Key {
        private static final Direction.Axis[] AXES = Direction.Axis.values();
        final VoxelShape shape;
        final int hash;

        Key(VoxelShape shape) {
            this.shape = shape;
            DiscreteVoxelShape cells = ((VoxelShapeAccess) shape).silicium$shape();
            int h = shape.getClass().getName().hashCode();
            h = 31 * h + cells.getXSize();
            h = 31 * h + cells.getYSize();
            h = 31 * h + cells.getZSize();
            for (Direction.Axis axis : AXES) {
                DoubleList coords = shape.getCoords(axis);
                for (int i = 0; i < coords.size(); i++) {
                    h = 31 * h + Double.hashCode(coords.getDouble(i));
                }
            }
            for (int x = 0; x < cells.getXSize(); x++) {
                for (int y = 0; y < cells.getYSize(); y++) {
                    for (int z = 0; z < cells.getZSize(); z++) {
                        if (cells.isFull(x, y, z)) {
                            h = 31 * h + ((x * 64 + y) * 64 + z);
                        }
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
            if (a.getClass() != b.getClass()) {
                return false;
            }
            DiscreteVoxelShape ca = ((VoxelShapeAccess) a).silicium$shape();
            DiscreteVoxelShape cb = ((VoxelShapeAccess) b).silicium$shape();
            if (ca.getClass() != cb.getClass() || ca.getXSize() != cb.getXSize() || ca.getYSize() != cb.getYSize()
                    || ca.getZSize() != cb.getZSize()) {
                return false;
            }
            for (Direction.Axis axis : AXES) {
                if (ca.firstFull(axis) != cb.firstFull(axis) || ca.lastFull(axis) != cb.lastFull(axis)) {
                    return false;
                }
                DoubleList pa = a.getCoords(axis);
                DoubleList pb = b.getCoords(axis);
                if (pa.size() != pb.size()) {
                    return false;
                }
                for (int i = 0; i < pa.size(); i++) {
                    if (Double.doubleToLongBits(pa.getDouble(i)) != Double.doubleToLongBits(pb.getDouble(i))) {
                        return false;
                    }
                }
            }
            for (int x = 0; x < ca.getXSize(); x++) {
                for (int y = 0; y < ca.getYSize(); y++) {
                    for (int z = 0; z < ca.getZSize(); z++) {
                        if (ca.isFull(x, y, z) != cb.isFull(x, y, z)) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }
    }
}
