package dev.denismasterherobrine.silicium.registry;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class CompactModelRegistry<V> extends AbstractMap<ModelResourceLocation, V> {
    private static final Map<Property<?>, String[]> VALUE_NAMES = new IdentityHashMap<>();

    private final Map<ModelResourceLocation, V> other = new HashMap<>();
    private final Map<ResourceLocation, BlockSlots> blocks = new HashMap<>();
    private Object2LongOpenHashMap<ModelResourceLocation> otherPrints;
    private int slotted;
    private EntrySet entrySet;

    private static final class BlockSlots {
        final ResourceLocation id;
        final Property<?>[] properties;
        final String[][] names;
        final int[] strides;
        final Object[] models;
        long[] prints;

        BlockSlots(ResourceLocation id, Property<?>[] properties, String[][] names, int[] strides, int size) {
            this.id = id;
            this.properties = properties;
            this.names = names;
            this.strides = strides;
            this.models = properties != null ? new Object[size] : null;
        }

        int slot(String variant) {
            int slot = 0;
            int pos = 0;
            int length = variant.length();
            for (int p = 0; p < this.properties.length; p++) {
                String name = this.properties[p].getName();
                if (p > 0) {
                    if (pos >= length || variant.charAt(pos) != ',') {
                        return -1;
                    }
                    pos++;
                }
                if (!variant.startsWith(name, pos) || pos + name.length() >= length || variant.charAt(pos + name.length()) != '=') {
                    return -1;
                }
                pos += name.length() + 1;
                int end = variant.indexOf(',', pos);
                if (end < 0) {
                    end = length;
                }
                int value = -1;
                String[] values = this.names[p];
                for (int v = 0; v < values.length; v++) {
                    if (values[v].length() == end - pos && variant.startsWith(values[v], pos)) {
                        value = v;
                        break;
                    }
                }
                if (value < 0) {
                    return -1;
                }
                slot += value * this.strides[p];
                pos = end;
            }
            return pos == length ? slot : -1;
        }

        String variant(int slot) {
            StringBuilder out = new StringBuilder();
            for (int p = 0; p < this.properties.length; p++) {
                if (p > 0) {
                    out.append(',');
                }
                out.append(this.properties[p].getName()).append('=').append(this.names[p][slot / this.strides[p] % this.names[p].length]);
            }
            return out.toString();
        }

        ModelResourceLocation key(int slot) {
            return new ModelResourceLocation(this.id, this.variant(slot));
        }
    }

    private BlockSlots slots(ResourceLocation id, boolean create) {
        BlockSlots slots = this.blocks.get(id);
        if (slots == null && create) {
            Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            slots = block != null ? layout(id, block) : new BlockSlots(id, null, null, null, 0);
            this.blocks.put(id, slots);
        }
        return slots;
    }

    private static BlockSlots layout(ResourceLocation id, Block block) {
        BlockState state = block.defaultBlockState();
        Property<?>[] properties = state.getValues().keySet().toArray(new Property<?>[0]);
        String[][] names = new String[properties.length][];
        int[] strides = new int[properties.length];
        long size = 1;
        for (int p = properties.length - 1; p >= 0; p--) {
            names[p] = valueNames(properties[p]);
            if (names[p] == null) {
                return new BlockSlots(id, null, null, null, 0);
            }
            strides[p] = (int) size;
            size *= names[p].length;
            if (size > 1 << 20) {
                return new BlockSlots(id, null, null, null, 0);
            }
        }
        return new BlockSlots(id, properties, names, strides, (int) size);
    }

    private static <T extends Comparable<T>> String[] valueNames(Property<T> property) {
        synchronized (VALUE_NAMES) {
            if (VALUE_NAMES.containsKey(property)) {
                return VALUE_NAMES.get(property);
            }
            String[] names = property.getPossibleValues().stream().map(property::getName).toArray(String[]::new);
            if (Set.of(names).size() != names.length) {
                names = null;
            }
            VALUE_NAMES.put(property, names);
            return names;
        }
    }

    private static int slot(BlockSlots slots, ModelResourceLocation key) {
        return slots != null && slots.properties != null ? slots.slot(key.variant()) : -1;
    }

    private static boolean isNamedVariant(String variant) {
        //? if neoforge {
        return variant.equals(ModelResourceLocation.INVENTORY_VARIANT) || variant.equals(ModelResourceLocation.STANDALONE_VARIANT);
        //?} else {
        /*return variant.equals(ModelResourceLocation.INVENTORY_VARIANT);
        *///?}
    }

    @SuppressWarnings("unchecked")
    private static <V> V value(BlockSlots slots, int slot) {
        return (V) slots.models[slot];
    }

    @Override
    public V get(Object key) {
        if (!(key instanceof ModelResourceLocation location)) {
            return null;
        }
        V model = this.other.get(location);
        if (model != null) {
            return model;
        }
        BlockSlots slots = this.blocks.get(location.id());
        int slot = slot(slots, location);
        return slot >= 0 ? value(slots, slot) : null;
    }

    @Override
    public boolean containsKey(Object key) {
        if (!(key instanceof ModelResourceLocation location)) {
            return false;
        }
        if (this.other.containsKey(location)) {
            return true;
        }
        BlockSlots slots = this.blocks.get(location.id());
        int slot = slot(slots, location);
        return slot >= 0 && slots.models[slot] != null;
    }

    @Override
    public V put(ModelResourceLocation key, V value) {
        Objects.requireNonNull(key);
        if (value != null && !isNamedVariant(key.variant())) {
            BlockSlots slots = slots(key.id(), true);
            int slot = slot(slots, key);
            if (slot >= 0) {
                V previous = value(slots, slot);
                if (previous == null && this.other.containsKey(key)) {
                    previous = this.other.remove(key);
                }
                if (slots.models[slot] == null) {
                    this.slotted++;
                }
                slots.models[slot] = value;
                return previous;
            }
        } else if (value == null) {
            V slotted = this.removeSlotted(key);
            if (slotted != null) {
                this.other.put(key, null);
                return slotted;
            }
        }
        return this.other.put(key, value);
    }

    @Override
    public V remove(Object key) {
        if (!(key instanceof ModelResourceLocation location)) {
            return null;
        }
        if (this.other.containsKey(location)) {
            return this.other.remove(location);
        }
        return this.removeSlotted(location);
    }

    private V removeSlotted(ModelResourceLocation location) {
        BlockSlots slots = this.blocks.get(location.id());
        int slot = slot(slots, location);
        if (slot < 0 || slots.models[slot] == null) {
            return null;
        }
        V previous = value(slots, slot);
        slots.models[slot] = null;
        this.slotted--;
        return previous;
    }

    public synchronized void putPrint(ModelResourceLocation key, long print) {
        if (!isNamedVariant(key.variant())) {
            BlockSlots slots = slots(key.id(), true);
            int slot = slot(slots, key);
            if (slot >= 0) {
                if (slots.prints == null) {
                    slots.prints = new long[slots.models.length];
                }
                slots.prints[slot] = print;
                return;
            }
        }
        if (this.otherPrints == null) {
            this.otherPrints = new Object2LongOpenHashMap<>();
        }
        this.otherPrints.put(key, print);
    }

    public synchronized void clearPrints() {
        this.otherPrints = null;
        for (BlockSlots slots : this.blocks.values()) {
            slots.prints = null;
        }
    }

    public synchronized Map<ModelResourceLocation, V> changedEntries(ChangeTest<V> changed) {
        Map<ModelResourceLocation, V> out = new ConcurrentHashMap<>();
        Object2LongOpenHashMap<ModelResourceLocation> prints = this.otherPrints;
        this.other.forEach((key, value) -> {
            if (value != null && changed.test(value, prints != null && prints.containsKey(key), prints != null ? prints.getLong(key) : 0)) {
                out.put(key, value);
            }
        });
        List<BlockSlots> all = new ArrayList<>(this.blocks.values());
        all.parallelStream().filter(slots -> slots.models != null).forEach(slots -> {
            for (int slot = 0; slot < slots.models.length; slot++) {
                V value = value(slots, slot);
                if (value != null && changed.test(value, slots.prints != null, slots.prints != null ? slots.prints[slot] : 0)) {
                    out.put(slots.key(slot), value);
                }
            }
        });
        return out;
    }

    @FunctionalInterface
    public interface ChangeTest<V> {
        boolean test(V value, boolean known, long print);
    }

    @Override
    public int size() {
        return this.other.size() + this.slotted;
    }

    @Override
    public void clear() {
        this.other.clear();
        this.blocks.clear();
        this.otherPrints = null;
        this.slotted = 0;
    }

    public int slottedEntries() {
        return this.slotted;
    }

    @Override
    public Set<Entry<ModelResourceLocation, V>> entrySet() {
        EntrySet set = this.entrySet;
        return set != null ? set : (this.entrySet = new EntrySet());
    }

    private final class EntrySet extends AbstractSet<Entry<ModelResourceLocation, V>> {
        @Override
        public Iterator<Entry<ModelResourceLocation, V>> iterator() {
            return new EntryIterator();
        }

        @Override
        public int size() {
            return CompactModelRegistry.this.size();
        }

        @Override
        public boolean contains(Object o) {
            if (!(o instanceof Entry<?, ?> entry) || !CompactModelRegistry.this.containsKey(entry.getKey())) {
                return false;
            }
            return Objects.equals(CompactModelRegistry.this.get(entry.getKey()), entry.getValue());
        }

        @Override
        public boolean remove(Object o) {
            if (this.contains(o)) {
                CompactModelRegistry.this.remove(((Entry<?, ?>) o).getKey());
                return true;
            }
            return false;
        }

        @Override
        public void clear() {
            CompactModelRegistry.this.clear();
        }
    }

    private final class SlotEntry implements Entry<ModelResourceLocation, V> {
        private final BlockSlots slots;
        private final int slot;
        private ModelResourceLocation key;

        SlotEntry(BlockSlots slots, int slot) {
            this.slots = slots;
            this.slot = slot;
        }

        @Override
        public ModelResourceLocation getKey() {
            ModelResourceLocation k = this.key;
            return k != null ? k : (this.key = this.slots.key(this.slot));
        }

        @Override
        public V getValue() {
            return value(this.slots, this.slot);
        }

        @Override
        public V setValue(V value) {
            if (value == null) {
                return CompactModelRegistry.this.put(this.getKey(), null);
            }
            V previous = value(this.slots, this.slot);
            this.slots.models[this.slot] = value;
            return previous;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Entry<?, ?> entry && this.getKey().equals(entry.getKey()) && Objects.equals(this.getValue(), entry.getValue());
        }

        @Override
        public int hashCode() {
            return this.getKey().hashCode() ^ Objects.hashCode(this.getValue());
        }

        @Override
        public String toString() {
            return this.getKey() + "=" + this.getValue();
        }
    }

    private final class EntryIterator implements Iterator<Entry<ModelResourceLocation, V>> {
        private final Iterator<Entry<ModelResourceLocation, V>> regular = CompactModelRegistry.this.other.entrySet().iterator();
        private final Iterator<BlockSlots> blockIterator = CompactModelRegistry.this.blocks.values().iterator();
        private BlockSlots block;
        private int slot = -1;
        private SlotEntry next;
        private boolean lastRegular;
        private SlotEntry last;

        private SlotEntry advance() {
            while (true) {
                if (this.block != null && this.block.models != null) {
                    Object[] models = this.block.models;
                    while (++this.slot < models.length) {
                        if (models[this.slot] != null) {
                            return new SlotEntry(this.block, this.slot);
                        }
                    }
                }
                if (!this.blockIterator.hasNext()) {
                    return null;
                }
                this.block = this.blockIterator.next();
                this.slot = -1;
            }
        }

        @Override
        public boolean hasNext() {
            if (this.regular.hasNext()) {
                return true;
            }
            if (this.next == null) {
                this.next = this.advance();
            }
            return this.next != null;
        }

        @Override
        public Entry<ModelResourceLocation, V> next() {
            if (this.regular.hasNext()) {
                this.lastRegular = true;
                return this.regular.next();
            }
            if (!this.hasNext()) {
                throw new NoSuchElementException();
            }
            this.lastRegular = false;
            this.last = this.next;
            this.next = null;
            return this.last;
        }

        @Override
        public void remove() {
            if (this.lastRegular) {
                this.regular.remove();
                return;
            }
            if (this.last == null || this.last.slots.models[this.last.slot] == null) {
                throw new IllegalStateException();
            }
            this.last.slots.models[this.last.slot] = null;
            CompactModelRegistry.this.slotted--;
            this.last = null;
        }
    }
}
