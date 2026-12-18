package dev.denismasterherobrine.silicium.stateid;

import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.AbstractReference2IntMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import java.util.List;
import java.util.NoSuchElementException;

final class StateIdTable<K> extends AbstractReference2IntMap<K> {
    private final List<K> byId;
    private int size;

    StateIdTable(List<K> byId, int size, int defaultReturnValue) {
        this.byId = byId;
        this.size = size;
        this.defRetValue = defaultReturnValue;
    }

    @Override
    public int getInt(Object key) {
        if (key instanceof StateIdHolder holder) {
            int id = holder.silicium$stateId();
            return id >= 0 ? id : this.defRetValue;
        }
        return this.defRetValue;
    }

    @Override
    public boolean containsKey(Object key) {
        return key instanceof StateIdHolder holder && holder.silicium$stateId() >= 0;
    }

    @Override
    public int put(K key, int value) {
        if (!(key instanceof StateIdHolder holder)) {
            throw new IllegalArgumentException("The block state id table only holds block states: " + key);
        }
        int old = holder.silicium$stateId();
        holder.silicium$setStateId(value);
        if (old < 0) {
            this.size++;
            return this.defRetValue;
        }
        return old;
    }

    @Override
    public int removeInt(Object key) {
        if (key instanceof StateIdHolder holder) {
            int old = holder.silicium$stateId();
            if (old >= 0) {
                holder.silicium$setStateId(-1);
                this.size--;
                return old;
            }
        }
        return this.defRetValue;
    }

    @Override
    public void clear() {
        for (K key : this.byId) {
            if (key instanceof StateIdHolder holder) {
                holder.silicium$setStateId(-1);
            }
        }
        this.size = 0;
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public ObjectSet<Entry<K>> reference2IntEntrySet() {
        return new AbstractObjectSet<>() {
            @Override
            public int size() {
                return StateIdTable.this.size;
            }

            @Override
            public ObjectIterator<Entry<K>> iterator() {
                return new ObjectIterator<>() {
                    private int index = advance(0);

                    private int advance(int from) {
                        List<K> list = StateIdTable.this.byId;
                        int i = from;
                        while (i < list.size() && (list.get(i) == null || getInt(list.get(i)) != i)) {
                            i++;
                        }
                        return i;
                    }

                    @Override
                    public boolean hasNext() {
                        return this.index < StateIdTable.this.byId.size();
                    }

                    @Override
                    public Entry<K> next() {
                        if (!hasNext()) {
                            throw new NoSuchElementException();
                        }
                        K key = StateIdTable.this.byId.get(this.index);
                        Entry<K> entry = new BasicEntry<>(key, this.index);
                        this.index = advance(this.index + 1);
                        return entry;
                    }
                };
            }
        };
    }
}
