package dev.denismasterherobrine.silicium.stateid;

import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
//? if >=1.20.2 {
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
//?} else {
/*import it.unimi.dsi.fastutil.objects.Object2IntMap;
*///?}
import java.lang.invoke.VarHandle;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class StateIds {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int TRIES = 5;
    private static final int READ_BACK = 4096;

    // Where opening a world or joining a server gives the block states other ids.
    private static volatile Executor registryThread = Runnable::run;
    private static volatile Runnable whenReplaced = () -> {
    };
    private static volatile WeakReference<Renumbered> dependent = new WeakReference<>(null);
    private static volatile boolean replaced;
    private static boolean started;

    private StateIds() {
    }

    // Something stored by state id.
    interface Renumbered {
        void beforeRenumbering();
    }

    public static void onClient(Executor mainThread, Runnable whenReplaced) {
        registryThread = mainThread;
        StateIds.whenReplaced = whenReplaced;
    }

    public static synchronized void afterLoading() {
        if (started || !FeatureManager.isEnabled(Feature.COMPACT_STATE_IDS)) {
            return;
        }
        started = true;
        registryThread.execute(() -> {
            try {
                IdTable table = IdTable.read();
                if (table != null) {
                    Background.execute(() -> giveIds(table, 1));
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS, "the block state registry is not as expected: " + e);
            }
        });
    }

    // Before that, ids change without notice: nothing may be stored by them.
    static boolean replaced() {
        return replaced;
    }

    static void tellBeforeRenumbering(Renumbered renumbered) {
        dependent = new WeakReference<>(renumbered);
    }

    static void beforeRenumbering() {
        Renumbered renumbered = dependent.get();
        if (renumbered != null) {
            renumbered.beforeRenumbering();
        }
    }

    // Not on the registry thread, millions of states take a while: they may get other ids meanwhile.
    private static void giveIds(IdTable table, int attempt) {
        String problem = table.giveIds();
        // The ids must reach every core before any thread can see the new table.
        VarHandle.fullFence();
        Background.schedule(() -> registryThread.execute(() -> replace(table, problem, attempt)), 100, TimeUnit.MILLISECONDS);
    }

    private static void replace(IdTable table, String problem, int attempt) {
        int states = problem == null ? table.statesWithGivenId() : -1;
        if (states < 0 && attempt < TRIES) {
            Background.execute(() -> giveIds(table, attempt + 1));
            return;
        }
        if (states < 0 || !table.replace(states)) {
            table.forgetIds();
            FeatureManager.disableAtRuntime(Feature.COMPACT_STATE_IDS, problem != null ? problem : states < 0
                    ? "the block states kept getting other ids"
                    : "the registry did not answer from the states' ids (another mod changes IdMapper.getId)");
            return;
        }
        replaced = true;
        long slots = Long.highestOneBit(Math.max(1L, (long) (states / 0.75f)) * 2 - 1);
        LOGGER.info("[Silicium] Block state ids: {} states keep their id themselves; the registry's id table (about {} MB) is released",
                states, (slots * 8) >> 20);
        whenReplaced.run();
    }

    //? if >=1.20.2 {
    private record IdTable(IdMapper<BlockState> mapper, Unsafe unsafe, long field, Reference2IntMap<BlockState> ids, List<BlockState> byId) {
    //?} else {
    /*private record IdTable(IdMapper<BlockState> mapper, Unsafe unsafe, long field, Object2IntMap<BlockState> ids, List<BlockState> byId) {
    *///?}
        @SuppressWarnings({"unchecked", "deprecation"})
        static IdTable read() throws ReflectiveOperationException {
            IdMapper<BlockState> mapper = Block.BLOCK_STATE_REGISTRY;
            Unsafe unsafe = UnsafeAccess.unsafe();
            //? if >=1.20.2 {
            long field = UnsafeAccess.fieldOffset(IdMapper.class, Names.field("net/minecraft/core/IdMapper", "tToId"), Reference2IntMap.class);
            Reference2IntMap<BlockState> ids = (Reference2IntMap<BlockState>) unsafe.getObjectVolatile(mapper, field);
            //?} else {
            /*long field = UnsafeAccess.fieldOffset(IdMapper.class, Names.field("net/minecraft/core/IdMapper", "tToId"), Object2IntMap.class);
            Object2IntMap<BlockState> ids = (Object2IntMap<BlockState>) unsafe.getObjectVolatile(mapper, field);
            *///?}
            List<BlockState> byId = (List<BlockState>) unsafe.getObjectVolatile(mapper, UnsafeAccess.fieldOffset(IdMapper.class,
                    Names.field("net/minecraft/core/IdMapper", "idToT"), List.class));
            return ids == null || byId == null || ids instanceof StateIdTable ? null : new IdTable(mapper, unsafe, field, ids, byId);
        }

        // Returns what does not fit together, or null.
        String giveIds() {
            try {
                int states = 0;
                for (int id = 0; id < this.byId.size(); id++) {
                    BlockState state = this.byId.get(id);
                    if (state == null) {
                        continue;
                    }
                    if (!(state instanceof StateIdHolder holder) || this.ids.getInt(state) != id) {
                        return "block state " + state + " does not have id " + id + " in the table";
                    }
                    holder.silicium$setStateId(id);
                    states++;
                }
                return states == this.ids.size() ? null : "the table holds " + this.ids.size() + " states, the list " + states;
            } catch (RuntimeException e) {
                return "the block state registry could not be read: " + e;
            }
        }

        // -1 if the registry has changed since the ids were given.
        int statesWithGivenId() {
            int states = 0;
            for (int id = 0; id < this.byId.size(); id++) {
                if (this.byId.get(id) instanceof StateIdHolder holder) {
                    if (holder.silicium$stateId() != id) {
                        return -1;
                    }
                    states++;
                }
            }
            return states == this.ids.size() && this.unsafe.getObjectVolatile(this.mapper, this.field) == this.ids ? states : -1;
        }

        @SuppressWarnings("deprecation")
        boolean replace(int states) {
            this.unsafe.putObjectVolatile(this.mapper, this.field,
                    new StateIdTable<>(this.byId, states, this.ids.defaultReturnValue(), StateIds::beforeRenumbering));
            int step = Math.max(1, this.byId.size() / READ_BACK);
            for (int id = 0; id < this.byId.size(); id += step) {
                BlockState state = this.byId.get(id);
                if (state != null && this.mapper.getId(state) != id) {
                    this.unsafe.putObjectVolatile(this.mapper, this.field, this.ids);
                    return false;
                }
            }
            return true;
        }

        void forgetIds() {
            for (BlockState state : this.byId) {
                if (state instanceof StateIdHolder holder) {
                    holder.silicium$setStateId(-1);
                }
            }
        }
    }
}
