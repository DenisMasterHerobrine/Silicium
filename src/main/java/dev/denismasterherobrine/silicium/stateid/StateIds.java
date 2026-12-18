package dev.denismasterherobrine.silicium.stateid;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import java.util.List;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class StateIds {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static volatile boolean done;

    private StateIds() {
    }

    @SuppressWarnings({"unchecked", "deprecation"})
    public static synchronized void afterLoading() {
        if (done || !FeatureManager.isEnabled(Feature.COMPACT_STATE_IDS)) {
            return;
        }
        done = true;
        IdMapper<BlockState> mapper = Block.BLOCK_STATE_REGISTRY;
        Unsafe unsafe;
        long tableOffset;
        Reference2IntMap<BlockState> table;
        List<BlockState> byId;
        try {
            unsafe = UnsafeAccess.unsafe();
            tableOffset = UnsafeAccess.fieldOffset(IdMapper.class, "tToId", Reference2IntMap.class);
            table = (Reference2IntMap<BlockState>) unsafe.getObjectVolatile(mapper, tableOffset);
            byId = (List<BlockState>) unsafe.getObjectVolatile(mapper, UnsafeAccess.fieldOffset(IdMapper.class, "idToT", List.class));
        } catch (ReflectiveOperationException | RuntimeException e) {
            FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS, "the block state registry is not as expected: " + e);
            return;
        }
        if (table == null || byId == null || table instanceof StateIdTable) {
            return;
        }
        int states = 0;
        for (int id = 0; id < byId.size(); id++) {
            BlockState state = byId.get(id);
            if (state == null) {
                continue;
            }
            if (!(state instanceof StateIdHolder holder) || table.getInt(state) != id) {
                forget(byId);
                FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS, "block state " + state + " does not have id " + id + " in the table");
                return;
            }
            holder.silicium$setStateId(id);
            states++;
        }
        if (states != table.size()) {
            forget(byId);
            FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS,
                    "the table holds " + table.size() + " states, the list " + states);
            return;
        }
        StateIdTable<BlockState> ids = new StateIdTable<>(byId, states, table.defaultReturnValue());
        // The ids must reach every core before any thread can see the new table.
        java.lang.invoke.VarHandle.fullFence();
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            forget(byId);
            return;
        }
        unsafe.putObjectVolatile(mapper, tableOffset, ids);
        for (int id = 0; id < byId.size(); id++) {
            BlockState state = byId.get(id);
            if (state != null && mapper.getId(state) != id) {
                unsafe.putObjectVolatile(mapper, tableOffset, table);
                forget(byId);
                FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS, "the registry did not answer from the states' ids (another mod changes IdMapper.getId)");
                return;
            }
        }
        long slots = Long.highestOneBit(Math.max(1L, (long) (states / 0.75f)) * 2 - 1);
        LOGGER.info("[Silicium] Block state ids: {} states keep their id themselves; the registry's id table (about {} MB) is released",
                states, (slots * 8) >> 20);
    }

    private static void forget(List<BlockState> byId) {
        for (BlockState state : byId) {
            if (state instanceof StateIdHolder holder) {
                holder.silicium$setStateId(-1);
            }
        }
    }
}
