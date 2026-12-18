package dev.denismasterherobrine.silicium.compat.modernfix;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import java.util.Set;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

final class CompactModelLocations extends AbstractSet<ModelResourceLocation> {
    private final ResourceLocation[] ids;
    private final String[] variants;
    private final int[] table;
    private final int mask;
    private volatile Set<ModelResourceLocation> changed;

    CompactModelLocations(Collection<ModelResourceLocation> source) {
        int size = source.size();
        this.ids = new ResourceLocation[size];
        this.variants = new String[size];
        int capacity = Integer.highestOneBit(Math.max(4, size + size / 2)) << 1;
        this.table = new int[capacity];
        this.mask = capacity - 1;
        int count = 0;
        for (ModelResourceLocation location : source) {
            if (count == size) {
                throw new IllegalStateException("the set changed while it was copied");
            }
            if (this.find(location.id(), location.variant()) >= 0) {
                continue;
            }
            this.ids[count] = location.id();
            this.variants[count] = location.variant();
            int slot = hash(location.id(), location.variant()) & this.mask;
            while (this.table[slot] != 0) {
                slot = (slot + 1) & this.mask;
            }
            this.table[slot] = count + 1;
            count++;
        }
        if (count != size) {
            throw new IllegalStateException("the set had " + size + " entries but " + count + " distinct ones");
        }
    }

    private static int hash(ResourceLocation id, String variant) {
        int h = (id.hashCode() * 31 + variant.hashCode()) * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    private int find(ResourceLocation id, String variant) {
        int slot = hash(id, variant) & this.mask;
        int entry;
        while ((entry = this.table[slot]) != 0) {
            int index = entry - 1;
            if (this.ids[index].equals(id) && this.variants[index].equals(variant)) {
                return index;
            }
            slot = (slot + 1) & this.mask;
        }
        return -1;
    }

    @Override
    public boolean contains(Object o) {
        Set<ModelResourceLocation> c = this.changed;
        if (c != null) {
            return c.contains(o);
        }
        return o instanceof ModelResourceLocation location && location.id() != null && location.variant() != null
                && this.find(location.id(), location.variant()) >= 0;
    }

    @Override
    public int size() {
        Set<ModelResourceLocation> c = this.changed;
        return c != null ? c.size() : this.ids.length;
    }

    @Override
    public Iterator<ModelResourceLocation> iterator() {
        Set<ModelResourceLocation> c = this.changed;
        if (c != null) {
            return c.iterator();
        }
        return new Iterator<>() {
            private int next;

            @Override
            public boolean hasNext() {
                return this.next < CompactModelLocations.this.ids.length;
            }

            @Override
            public ModelResourceLocation next() {
                if (!this.hasNext()) {
                    throw new NoSuchElementException();
                }
                int index = this.next++;
                return new ModelResourceLocation(CompactModelLocations.this.ids[index], CompactModelLocations.this.variants[index]);
            }
        };
    }

    private synchronized Set<ModelResourceLocation> changed() {
        Set<ModelResourceLocation> c = this.changed;
        if (c == null) {
            c = new LinkedHashSet<>(this.ids.length * 4 / 3 + 1);
            for (ModelResourceLocation location : this) {
                c.add(location);
            }
            this.changed = c;
        }
        return c;
    }

    @Override
    public boolean add(ModelResourceLocation location) {
        return this.changed().add(location);
    }

    @Override
    public boolean remove(Object o) {
        return this.changed().remove(o);
    }

    @Override
    public void clear() {
        this.changed().clear();
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        return this.changed().removeAll(c);
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        return this.changed().retainAll(c);
    }

    @Override
    public boolean removeIf(java.util.function.Predicate<? super ModelResourceLocation> filter) {
        return this.changed().removeIf(filter);
    }
}
