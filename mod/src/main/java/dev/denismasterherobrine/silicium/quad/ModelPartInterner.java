package dev.denismasterherobrine.silicium.quad;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.world.item.ItemDisplayContext;
//? if !fabric {
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
//?}
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModelPartInterner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static volatile Tables active;

    private static final class Tables {
        final Map<IdentityKey, ItemTransforms> transforms = new HashMap<>();
        //? if !fabric {
        final Map<List<RenderType>, ChunkRenderTypeSet> renderTypeSets = new HashMap<>();
        //?}
        final Map<List<RenderType>, List<RenderType>> renderTypeLists = new HashMap<>();
        long seen;
        long shared;
    }

    private record IdentityKey(Object[] parts) {
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof IdentityKey other) || other.parts.length != this.parts.length) {
                return false;
            }
            for (int i = 0; i < this.parts.length; i++) {
                if (this.parts[i] != other.parts[i]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = 1;
            for (Object part : this.parts) {
                hash = 31 * hash + System.identityHashCode(part);
            }
            return hash;
        }

        @Override
        public String toString() {
            return Arrays.toString(this.parts);
        }
    }

    private ModelPartInterner() {
    }

    public static void begin() {
        active = FeatureManager.isEnabled(Feature.BAKED_QUAD_DEDUP) ? new Tables() : null;
    }

    public static void end() {
        Tables tables = active;
        active = null;
        if (tables != null && tables.seen > 0) {
            LOGGER.info("[Silicium] Model parts: {} display transforms and render type sets added to models, {} replaced by a shared identical one",
                    tables.seen, tables.shared);
        }
    }

    public static boolean active() {
        return active != null && !FeatureManager.isRuntimeDisabled(Feature.BAKED_QUAD_DEDUP);
    }

    public static ItemTransforms transforms(ItemTransforms transforms) {
        Tables tables = active;
        if (tables == null || transforms == null || transforms.getClass() != ItemTransforms.class) {
            return transforms;
        }
        List<Object> parts = new ArrayList<>();
        //? if >=1.21.4 {
        /*parts.add(transforms.thirdPersonLeftHand());
        parts.add(transforms.thirdPersonRightHand());
        parts.add(transforms.firstPersonLeftHand());
        parts.add(transforms.firstPersonRightHand());
        parts.add(transforms.head());
        parts.add(transforms.gui());
        parts.add(transforms.ground());
        parts.add(transforms.fixed());
        *///?} else {
        parts.add(transforms.thirdPersonLeftHand);
        parts.add(transforms.thirdPersonRightHand);
        parts.add(transforms.firstPersonLeftHand);
        parts.add(transforms.firstPersonRightHand);
        parts.add(transforms.head);
        parts.add(transforms.gui);
        parts.add(transforms.ground);
        parts.add(transforms.fixed);
        //?}
        //? if !fabric {
        for (Map.Entry<ItemDisplayContext, ItemTransform> entry : modded(transforms).entrySet()) {
            parts.add(entry.getKey());
            parts.add(entry.getValue());
        }
        //?}
        IdentityKey key = new IdentityKey(parts.toArray());
        synchronized (tables) {
            return count(tables, tables.transforms.putIfAbsent(key, transforms), transforms);
        }
    }

    //? if (neoforge && <1.21.4) || forge {
    public static ChunkRenderTypeSet renderTypes(ChunkRenderTypeSet set) {
        Tables tables = active;
        if (tables == null || set == null || set.getClass() != ChunkRenderTypeSet.class) {
            return set;
        }
        List<RenderType> key = set.asList();
        synchronized (tables) {
            return count(tables, tables.renderTypeSets.putIfAbsent(key, set), set);
        }
    }

    public static List<RenderType> renderTypeList(List<RenderType> list) {
        Tables tables = active;
        if (tables == null || list == null || !list.getClass().getName().startsWith("java.util.ImmutableCollections$")) {
            return list;
        }
        synchronized (tables) {
            return count(tables, tables.renderTypeLists.putIfAbsent(list, list), list);
        }
    }
    //?}

    //? if !fabric {
    private static Map<ItemDisplayContext, ItemTransform> modded(ItemTransforms transforms) {
        //? if >=1.21.4 {
        /*return transforms.moddedTransforms();
        *///?} else {
        return transforms.moddedTransforms;
        //?}
    }
    //?}

    private static <T> T count(Tables tables, T existing, T given) {
        tables.seen++;
        if (existing != null && existing != given) {
            tables.shared++;
            return existing;
        }
        return given;
    }
}
