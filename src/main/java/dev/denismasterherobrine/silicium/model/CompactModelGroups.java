package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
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
import java.util.NoSuchElementException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompactModelGroups extends AbstractObject2IntMap<BlockState> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int ABSENT = Integer.MIN_VALUE;
    private static volatile boolean failed;

    private final IdMapper<BlockState> ids;
    private final int[] groups;
    private final Reference2IntOpenHashMap<BlockState> unregistered;
    private final int size;
    private static volatile boolean reported;

    private CompactModelGroups(IdMapper<BlockState> ids, int[] groups, Reference2IntOpenHashMap<BlockState> unregistered, int size,
                               int defaultValue) {
        this.ids = ids;
        this.groups = groups;
        this.unregistered = unregistered;
        this.size = size;
        this.defRetValue = defaultValue;
        unregistered.defaultReturnValue(defaultValue);
    }

    private static void skipped(String reason) {
        if (!reported) {
            reported = true;
            LOGGER.info("[Silicium] Model groups left as they are: {}", reason);
        }
    }

    public static void afterLoading() {
        if (failed || !FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM)) {
            return;
        }
        try {
            ModelManager manager = Minecraft.getInstance().getModelManager();
            Field field = ModelManager.class.getDeclaredField("modelGroups");
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != Object2IntMap.class) {
                throw new NoSuchFieldException("modelGroups is not an Object2IntMap");
            }
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Object2IntMap<BlockState> original = (Object2IntMap<BlockState>) field.get(manager);
            if (original == null || original instanceof CompactModelGroups || original.size() < 4096) {
                return;
            }
            if (!original.getClass().getName().startsWith("it.unimi.dsi.fastutil.")) {
                skipped("another mod's map (" + original.getClass().getName() + ")");
                return;
            }
            CompactModelGroups compact = of(original);
            if (compact == null) {
                skipped("its entries did not map to distinct block states");
                return;
            }
            field.set(manager, compact);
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
            LOGGER.info("[Silicium] Model groups of {} block states kept in an array", compact.size);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            skipped(e.toString());
        }
    }

    private static CompactModelGroups of(Object2IntMap<BlockState> original) {
        IdMapper<BlockState> ids = Block.BLOCK_STATE_REGISTRY;
        int[] groups = new int[ids.size()];
        Arrays.fill(groups, ABSENT);
        Reference2IntOpenHashMap<BlockState> unregistered = new Reference2IntOpenHashMap<>();
        int size = 0;
        synchronized (original) {
            for (Object2IntMap.Entry<BlockState> entry : original.object2IntEntrySet()) {
                if (entry.getIntValue() == ABSENT) {
                    return null;
                }
                int id = ids.getId(entry.getKey());
                if (id < 0 || id >= groups.length || ids.byId(id) != entry.getKey()) {
                    unregistered.put(entry.getKey(), entry.getIntValue());
                    size++;
                    continue;
                }
                if (groups[id] == ABSENT) {
                    size++;
                }
                groups[id] = entry.getIntValue();
            }
        }
        unregistered.trim();
        return size == original.size() ? new CompactModelGroups(ids, groups, unregistered, size, original.defaultReturnValue()) : null;
    }

    @Override
    public int getInt(Object key) {
        if (key instanceof BlockState state) {
            int id = this.ids.getId(state);
            if (id >= 0 && id < this.groups.length && this.ids.byId(id) == state) {
                int group = this.groups[id];
                return group == ABSENT ? this.defRetValue : group;
            }
            return this.unregistered.getInt(state);
        }
        return this.defRetValue;
    }

    @Override
    public boolean containsKey(Object key) {
        if (key instanceof BlockState state) {
            int id = this.ids.getId(state);
            if (id >= 0 && id < this.groups.length && this.ids.byId(id) == state) {
                return this.groups[id] != ABSENT;
            }
            return this.unregistered.containsKey(state);
        }
        return false;
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public ObjectSet<Object2IntMap.Entry<BlockState>> object2IntEntrySet() {
        return new AbstractObjectSet<>() {
            @Override
            public int size() {
                return CompactModelGroups.this.size;
            }

            @Override
            public ObjectIterator<Object2IntMap.Entry<BlockState>> iterator() {
                return new ObjectIterator<>() {
                    private int next = advance(0);

                    private int advance(int from) {
                        int i = from;
                        while (i < CompactModelGroups.this.groups.length && CompactModelGroups.this.groups[i] == ABSENT) {
                            i++;
                        }
                        return i;
                    }

                    private final ObjectIterator<Reference2IntMap.Entry<BlockState>> rest = CompactModelGroups.this.unregistered.reference2IntEntrySet().iterator();

                    @Override
                    public boolean hasNext() {
                        return this.next < CompactModelGroups.this.groups.length || this.rest.hasNext();
                    }

                    @Override
                    public Object2IntMap.Entry<BlockState> next() {
                        if (this.next >= CompactModelGroups.this.groups.length) {
                            if (!this.rest.hasNext()) {
                                throw new NoSuchElementException();
                            }
                            Reference2IntMap.Entry<BlockState> entry = this.rest.next();
                            return new BasicEntry<>(entry.getKey(), entry.getIntValue());
                        }
                        int id = this.next;
                        this.next = this.advance(id + 1);
                        return new BasicEntry<>(CompactModelGroups.this.ids.byId(id), CompactModelGroups.this.groups[id]);
                    }
                };
            }
        };
    }
}
