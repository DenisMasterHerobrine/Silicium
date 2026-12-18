package dev.denismasterherobrine.silicium.scandata;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.Set;
import java.util.function.Supplier;

final class LazyScanSet<T> extends AbstractSet<T> {
    private final Supplier<Set<T>> rescan;
    private volatile Set<T> data;
    private long lastUsed;
    private volatile boolean mutated;

    LazyScanSet(Supplier<Set<T>> rescan) {
        this.rescan = rescan;
    }

    private Set<T> data() {
        this.lastUsed = System.nanoTime();
        Set<T> set = this.data;
        if (set == null) {
            synchronized (this) {
                set = this.data;
                if (set == null) {
                    this.data = set = this.rescan.get();
                }
            }
        }
        return set;
    }

    @Override
    public Iterator<T> iterator() {
        return this.data().iterator();
    }

    @Override
    public int size() {
        return this.data().size();
    }

    @Override
    public boolean contains(Object o) {
        return this.data().contains(o);
    }

    synchronized boolean releaseIfUnused(long cutoff) {
        if (this.data == null || this.mutated || this.lastUsed - cutoff > 0) {
            return false;
        }
        this.data = null;
        return true;
    }

    boolean loaded() {
        return this.data != null;
    }

    @Override
    public boolean add(T t) {
        this.mutated = true;
        return this.data().add(t);
    }

    @Override
    public boolean remove(Object o) {
        this.mutated = true;
        return this.data().remove(o);
    }

    @Override
    public boolean addAll(Collection<? extends T> c) {
        this.mutated = true;
        return this.data().addAll(c);
    }

    @Override
    public void clear() {
        this.mutated = true;
        this.data().clear();
    }
}
