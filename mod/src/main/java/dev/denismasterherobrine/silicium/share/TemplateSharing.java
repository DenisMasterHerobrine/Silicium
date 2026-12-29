package dev.denismasterherobrine.silicium.share;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

// The blocks of structure templates: records of a position, a state and, rarely, data. Most are air or stone at a few thousand positions.
public final class TemplateSharing {
    // A newer block takes the place of an older one: what is lost is only the chance to share it.
    private static final int BLOCK_SLOTS = 1 << 20;
    private static final int POSITION_SLOTS = 1 << 16;
    private static final long IDLE_NANOS = 60_000_000_000L;
    private static final LongAdder SEEN = new LongAdder();
    private static final LongAdder SHARED = new LongAdder();
    private static volatile Tables tables;
    private static volatile long lastUse;
    private static volatile int state;

    private record Tables(StructureTemplate.StructureBlockInfo[] blocks, BlockPos[] positions) {
    }

    private TemplateSharing() {
    }

    // Templates load on many threads. A lost write only costs a chance to share.
    public static void share(List<StructureTemplate.StructureBlockInfo> blocks) {
        if (blocks == null || blocks.isEmpty() || !enabled()) {
            return;
        }
        lastUse = System.nanoTime();
        Tables known = tables;
        if (known == null) {
            tables = known = new Tables(new StructureTemplate.StructureBlockInfo[BLOCK_SLOTS], new BlockPos[POSITION_SLOTS]);
        }
        Tables current = known;
        int[] shared = new int[1];
        try {
            blocks.replaceAll(block -> {
                StructureTemplate.StructureBlockInfo same = canonical(current, block);
                if (same != block) {
                    shared[0]++;
                }
                return same;
            });
        } catch (UnsupportedOperationException e) {
            return; // some mod's own list
        }
        SEEN.add(blocks.size());
        SHARED.add(shared[0]);
    }

    private static StructureTemplate.StructureBlockInfo canonical(Tables known, StructureTemplate.StructureBlockInfo block) {
        // A subclass of the position can be moved.
        if (block == null || block.nbt() != null || block.pos() == null || block.pos().getClass() != BlockPos.class) {
            return block;
        }
        BlockPos pos = block.pos();
        BlockState blockState = block.state();
        int hash = mix(pos.getX() + 31 * (pos.getY() + 31 * pos.getZ()));
        int slot = mix(hash ^ System.identityHashCode(blockState)) & BLOCK_SLOTS - 1;
        StructureTemplate.StructureBlockInfo same = known.blocks[slot];
        if (same != null && same.state() == blockState && same.pos().equals(pos)) {
            return same;
        }
        BlockPos samePos = known.positions[hash & POSITION_SLOTS - 1];
        if (samePos == null || !samePos.equals(pos)) {
            known.positions[hash & POSITION_SLOTS - 1] = samePos = pos;
        }
        same = samePos == pos ? block : new StructureTemplate.StructureBlockInfo(samePos, blockState, null);
        known.blocks[slot] = same;
        return same;
    }

    private static int mix(int value) {
        int mixed = value * 0x9E3779B9;
        return mixed ^ mixed >>> 15;
    }

    private static boolean enabled() {
        int known = state;
        if (known == 0) {
            state = known = FeatureManager.isEnabled(Feature.VALUE_SHARING) && plain() ? 1 : 2;
        }
        return known == 1;
    }

    // What a mixin adds to a block would belong to one template.
    private static boolean plain() {
        List<Class<?>> fields = new ArrayList<>();
        for (Field field : StructureTemplate.StructureBlockInfo.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                fields.add(field.getType());
            }
        }
        return fields.size() == 3 && fields.containsAll(List.of(BlockPos.class, BlockState.class, CompoundTag.class));
    }

    // The tables would keep the blocks of templates that are gone.
    public static void forgetIfIdle() {
        if (tables != null && System.nanoTime() - lastUse > IDLE_NANOS) {
            tables = null;
        }
    }

    static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("templateBlocks", SEEN.sum());
        result.put("templateBlocksShared", SHARED.sum());
    }
}
