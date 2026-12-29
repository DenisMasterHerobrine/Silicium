package dev.denismasterherobrine.silicium.stateid;

import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import dev.denismasterherobrine.silicium.report.Benchmark;
import it.unimi.dsi.fastutil.objects.AbstractObject2IntMap;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompactModelGroups<K> extends AbstractObject2IntMap<K> implements StateIds.Renumbered {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int ABSENT = Integer.MIN_VALUE;
    private static volatile boolean failed;
    private static volatile boolean reported;

    private final IdMapper<K> ids;
    private final int size;
    private volatile Groups<K> groups;

    // byId: the group of every state id. others: states without an id. states: whose ids byId goes by, once they are about to change.
    private record Groups<K>(int[] byId, Reference2IntOpenHashMap<K> others, Object[] states) {
    }

    private CompactModelGroups(IdMapper<K> ids, Groups<K> groups, int size, int defaultValue) {
        this.ids = ids;
        this.groups = groups;
        this.size = size;
        this.defRetValue = defaultValue;
    }

    private static void skipped(String reason) {
        if (!reported) {
            reported = true;
            LOGGER.info("[Silicium] Model groups left as they are: {}", reason);
        }
    }

    public static void afterLoading() {
        if (failed || !StateIds.replaced()) {
            return;
        }
        try {
            ModelManager manager = Minecraft.getInstance().getModelManager();
            Field field = ModelManager.class.getDeclaredField(
                    Names.field("net/minecraft/client/resources/model/ModelManager", "modelGroups"));
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != Object2IntMap.class) {
                throw new NoSuchFieldException("modelGroups is not an Object2IntMap");
            }
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Object2IntMap<BlockState> original = (Object2IntMap<BlockState>) field.get(manager);
            // Mostly empty right after loading: ModernFix loads models on demand and keeps adding their groups
            if (original == null || original instanceof CompactModelGroups || original.size() < Math.max(4096, Block.BLOCK_STATE_REGISTRY.size() / 2)) {
                return;
            }
            if (!original.getClass().getName().startsWith("it.unimi.dsi.fastutil.")) {
                skipped("another mod's map (" + original.getClass().getName() + ")");
                return;
            }
            CompactModelGroups<BlockState> compact = of(original, Block.BLOCK_STATE_REGISTRY);
            if (compact == null) {
                skipped("its entries did not map to distinct block states");
                return;
            }
            StateIds.tellBeforeRenumbering(compact);
            field.set(manager, compact);
            if (Benchmark.SELFTEST) {
                checked = new Checked(compact, original, idsOf(original));
            }
            //? if neoforge {
            Object bakery = manager.getModelBakery();
            if (bakery != null) {
                for (Class<?> c = bakery.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Object2IntMap.class) {
                            long offset = UnsafeAccess.unsafe().objectFieldOffset(f);
                            if (UnsafeAccess.unsafe().getObject(bakery, offset) == original) {
                                UnsafeAccess.unsafe().putObjectVolatile(bakery, offset, compact);
                            }
                        }
                    }
                }
            }
            //?}
            LOGGER.info("[Silicium] Model groups of {} block states kept in an array", compact.size);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            skipped(e.toString());
        }
    }

    // Self-test only: the game's own map, and the ids its states had then.
    private record Checked(CompactModelGroups<BlockState> compact, Object2IntMap<BlockState> original, Reference2IntOpenHashMap<BlockState> ids) {
    }

    private static Checked checked;

    private static Reference2IntOpenHashMap<BlockState> idsOf(Object2IntMap<BlockState> groups) {
        Reference2IntOpenHashMap<BlockState> ids = new Reference2IntOpenHashMap<>();
        groups.keySet().forEach(state -> ids.put(state, Block.getId(state)));
        return ids;
    }

    public static List<String> selfTest() {
        Checked now = checked;
        if (now == null) {
            return List.of();
        }
        int wrong = 0;
        int renumbered = 0;
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            if (now.compact.getInt(state) != now.original.getInt(state) || now.compact.containsKey(state) != now.original.containsKey(state)) {
                wrong++;
            }
            if (now.ids.containsKey(state) && now.ids.getInt(state) != Block.getId(state)) {
                renumbered++;
            }
        }
        return List.of("Model groups: " + Block.BLOCK_STATE_REGISTRY.size() + " block states checked, " + wrong + " mismatched ("
                + renumbered + " have another id than after loading)");
    }

    static <K> CompactModelGroups<K> of(Object2IntMap<K> original, IdMapper<K> ids) {
        Groups<K> groups = noGroups(ids, original.defaultReturnValue());
        int size = 0;
        synchronized (original) {
            for (Object2IntMap.Entry<K> entry : original.object2IntEntrySet()) {
                if (entry.getIntValue() == ABSENT) {
                    return null;
                }
                if (store(groups, ids, entry.getKey(), entry.getIntValue())) {
                    size++;
                }
            }
        }
        groups.others.trim();
        return size == original.size() ? new CompactModelGroups<>(ids, groups, size, original.defaultReturnValue()) : null;
    }

    private static <K> Groups<K> noGroups(IdMapper<K> ids, int defaultValue) {
        int[] byId = new int[ids.size()];
        Arrays.fill(byId, ABSENT);
        Reference2IntOpenHashMap<K> others = new Reference2IntOpenHashMap<>();
        others.defaultReturnValue(defaultValue);
        return new Groups<>(byId, others, null);
    }

    private static <K> boolean store(Groups<K> groups, IdMapper<K> ids, K state, int group) {
        int id = ids.getId(state);
        if (id < 0 || id >= groups.byId.length || ids.byId(id) != state) {
            groups.others.put(state, group);
            return true;
        }
        boolean added = groups.byId[id] == ABSENT;
        groups.byId[id] = group;
        return added;
    }

    // Opening a world or joining a server can give every state another id.
    @Override
    public synchronized void beforeRenumbering() {
        Groups<K> now = this.groups;
        if (now.states == null) {
            Object[] states = new Object[now.byId.length];
            for (int id = 0; id < states.length; id++) {
                states[id] = now.byId[id] == ABSENT ? null : this.ids.byId(id);
            }
            this.groups = new Groups<>(now.byId, now.others, states);
        }
    }

    private Groups<K> groups() {
        Groups<K> now = this.groups;
        return now.states == null ? now : byNewIds();
    }

    @SuppressWarnings("unchecked")
    private synchronized Groups<K> byNewIds() {
        Groups<K> old = this.groups;
        if (old.states == null) {
            return old;
        }
        Groups<K> now = noGroups(this.ids, this.defRetValue);
        for (int id = 0; id < old.byId.length; id++) {
            if (old.states[id] != null) {
                store(now, this.ids, (K) old.states[id], old.byId[id]);
            }
        }
        for (Reference2IntMap.Entry<K> entry : old.others.reference2IntEntrySet()) {
            store(now, this.ids, entry.getKey(), entry.getIntValue());
        }
        now.others.trim();
        this.groups = now;
        return now;
    }

    private int group(Object key) {
        if (!(key instanceof StateIdHolder)) {
            return ABSENT;
        }
        @SuppressWarnings("unchecked")
        K state = (K) key;
        Groups<K> now = groups();
        int id = this.ids.getId(state);
        if (id >= 0 && id < now.byId.length && now.byId[id] != ABSENT && this.ids.byId(id) == state) {
            return now.byId[id];
        }
        // Also a state that got its id after the others were sorted
        return now.others.getOrDefault(state, ABSENT);
    }

    @Override
    public int getInt(Object key) {
        int group = group(key);
        return group == ABSENT ? this.defRetValue : group;
    }

    @Override
    public boolean containsKey(Object key) {
        return group(key) != ABSENT;
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public ObjectSet<Object2IntMap.Entry<K>> object2IntEntrySet() {
        return new AbstractObjectSet<>() {
            @Override
            public int size() {
                return CompactModelGroups.this.size;
            }

            @Override
            public ObjectIterator<Object2IntMap.Entry<K>> iterator() {
                Groups<K> now = groups();
                return new ObjectIterator<>() {
                    private final ObjectIterator<Reference2IntMap.Entry<K>> others = now.others.reference2IntEntrySet().iterator();
                    private int next = advance(0);

                    private int advance(int from) {
                        int i = from;
                        while (i < now.byId.length && now.byId[i] == ABSENT) {
                            i++;
                        }
                        return i;
                    }

                    @Override
                    public boolean hasNext() {
                        return this.next < now.byId.length || this.others.hasNext();
                    }

                    @Override
                    public Object2IntMap.Entry<K> next() {
                        if (this.next >= now.byId.length) {
                            if (!this.others.hasNext()) {
                                throw new NoSuchElementException();
                            }
                            Reference2IntMap.Entry<K> entry = this.others.next();
                            return new BasicEntry<>(entry.getKey(), entry.getIntValue());
                        }
                        int id = this.next;
                        this.next = this.advance(id + 1);
                        return new BasicEntry<>(CompactModelGroups.this.ids.byId(id), now.byId[id]);
                    }
                };
            }
        };
    }
}
