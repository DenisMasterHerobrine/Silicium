package dev.denismasterherobrine.silicium.stateid;

import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
//? if >=1.20.2 {
import it.unimi.dsi.fastutil.objects.AbstractReference2IntMap;
//?} else {
/*import it.unimi.dsi.fastutil.objects.AbstractObject2IntMap;
*///?}
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import java.util.List;
import java.util.NoSuchElementException;

//? if >=1.20.2 {
final class StateIdTable<K> extends AbstractReference2IntMap<K> {
//?} else {
/*final class StateIdTable<K> extends AbstractObject2IntMap<K> {
*///?}
    private final List<K> byId;
    private final Runnable beforeRenumbering;
    private int size;

    StateIdTable(List<K> byId, int size, int defaultReturnValue, Runnable beforeRenumbering) {
        this.byId = byId;
        this.size = size;
        this.defRetValue = defaultReturnValue;
        this.beforeRenumbering = beforeRenumbering;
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
        if (old >= 0 && old != value) {
            this.beforeRenumbering.run();
        }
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
                this.beforeRenumbering.run();
                holder.silicium$setStateId(-1);
                this.size--;
                return old;
            }
        }
        return this.defRetValue;
    }

    @Override
    public void clear() {
        this.beforeRenumbering.run();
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
    //? if >=1.20.2 {
    public ObjectSet<Entry<K>> reference2IntEntrySet() {
    //?} else {
    /*public ObjectSet<Entry<K>> object2IntEntrySet() {
    *///?}
        return new AbstractObjectSet<>() {
            @Override
            public int size() {
                return StateIdTable.this.size;
            }

            @Override
            public ObjectIterator<Entry<K>> iterator() {
                return new ObjectIterator<>() {
                    private int index = advance(0);
                    private K last;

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
                        Entry<K> entry = new IdEntry(key, this.index);
                        this.index = advance(this.index + 1);
                        this.last = key;
                        return entry;
                    }

                    @Override
                    public void remove() {
                        if (this.last == null) {
                            throw new IllegalStateException();
                        }
                        removeInt(this.last);
                        this.last = null;
                    }
                };
            }
        };
    }

    private final class IdEntry extends BasicEntry<K> {
        IdEntry(K key, int value) {
            super(key, value);
        }

        @Override
        public int setValue(int value) {
            int old = this.value;
            StateIdTable.this.put(this.key, value);
            this.value = value;
            return old;
        }
    }
}
