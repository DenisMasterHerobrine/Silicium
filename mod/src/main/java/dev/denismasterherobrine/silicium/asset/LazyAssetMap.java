package dev.denismasterherobrine.silicium.asset;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LazyAssetMap<V> extends AbstractMap<ResourceLocation, V> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private static final class Slot<V> {
        volatile V value;
        long lastUsed;
    }

    private final String name;
    private final Set<ResourceLocation> files;
    private final Function<ResourceLocation, V> loader;
    private final Map<ResourceLocation, Slot<V>> slots = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, V> added = new ConcurrentHashMap<>();
    private final Set<ResourceLocation> removed = ConcurrentHashMap.newKeySet();
    // Files that could not be read: not tried again, whatever draws the entity asks in every frame.
    private final Set<ResourceLocation> broken = ConcurrentHashMap.newKeySet();
    private volatile boolean allTried;

    public LazyAssetMap(String name, Set<ResourceLocation> files, Function<ResourceLocation, V> loader) {
        this.name = name;
        this.files = Set.copyOf(files);
        this.loader = loader;
    }

    public String name() {
        return this.name;
    }

    @Override
    public V get(Object key) {
        if (!(key instanceof ResourceLocation location)) {
            return null;
        }
        V put = this.added.get(location);
        if (put != null) {
            return put;
        }
        if (!this.files.contains(location) || this.removed.contains(location) || this.broken.contains(location)) {
            return null;
        }
        Slot<V> slot = this.slots.computeIfAbsent(location, k -> new Slot<>());
        slot.lastUsed = System.nanoTime();
        V value = slot.value;
        if (value == null) {
            synchronized (slot) {
                value = slot.value;
                if (value == null) {
                    long start = System.nanoTime();
                    value = this.load(location);
                    LazyAssets.loaded(System.nanoTime() - start);
                    slot.value = value;
                }
            }
        }
        return value;
    }

    private V load(ResourceLocation location) {
        try {
            V value = this.loader.apply(location);
            if (value != null) {
                return value;
            }
        } catch (RuntimeException e) {
            LOGGER.error("[Silicium] Could not read {}: it counts as missing", location, e);
        }
        this.broken.add(location);
        return null;
    }

    @Override
    public boolean containsKey(Object key) {
        return key instanceof ResourceLocation location && (this.added.containsKey(location)
                || this.files.contains(location) && !this.removed.contains(location) && !this.broken.contains(location));
    }

    @Override
    public V put(ResourceLocation key, V value) {
        V previous = this.containsKey(key) ? this.get(key) : null;
        this.removed.remove(key);
        this.added.put(key, value);
        return previous;
    }

    @Override
    public V remove(Object key) {
        if (!(key instanceof ResourceLocation location) || !this.containsKey(location)) {
            return null;
        }
        V previous = this.get(location);
        this.added.remove(location);
        this.removed.add(location);
        this.slots.remove(location);
        return previous;
    }

    @Override
    public void clear() {
        this.added.clear();
        this.removed.addAll(this.files);
        this.slots.clear();
    }

    // Everything is read first: a broken file has no entry, and size() must be exactly what entrySet() has.
    private Set<ResourceLocation> keys() {
        if (!this.allTried) {
            this.files.parallelStream().forEach(this::get);
            this.allTried = true;
        }
        Set<ResourceLocation> keys = new LinkedHashSet<>(this.files);
        keys.removeAll(this.removed);
        keys.removeAll(this.broken);
        keys.addAll(this.added.keySet());
        return keys;
    }

    @Override
    public int size() {
        return this.keys().size();
    }

    @Override
    public boolean isEmpty() {
        return this.added.isEmpty() && this.removed.containsAll(this.files);
    }

    @Override
    public Set<Map.Entry<ResourceLocation, V>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Map.Entry<ResourceLocation, V>> iterator() {
                Iterator<ResourceLocation> keys = LazyAssetMap.this.keys().iterator();
                return new Iterator<>() {
                    private ResourceLocation last;

                    @Override
                    public boolean hasNext() {
                        return keys.hasNext();
                    }

                    @Override
                    public Map.Entry<ResourceLocation, V> next() {
                        this.last = keys.next();
                        ResourceLocation key = this.last;
                        return new AbstractMap.SimpleEntry<>(key, LazyAssetMap.this.get(key)) {
                            @Override
                            public V setValue(V value) {
                                super.setValue(value);
                                return LazyAssetMap.this.put(key, value);
                            }
                        };
                    }

                    @Override
                    public void remove() {
                        LazyAssetMap.this.remove(this.last);
                    }
                };
            }

            @Override
            public int size() {
                return LazyAssetMap.this.size();
            }
        };
    }

    int releaseUnused(long cutoff) {
        int released = 0;
        for (Slot<V> slot : this.slots.values()) {
            if (slot.value != null && slot.lastUsed - cutoff < 0) {
                synchronized (slot) {
                    if (slot.value != null && slot.lastUsed - cutoff < 0) {
                        slot.value = null;
                        released++;
                    }
                }
            }
        }
        return released;
    }

    int files() {
        return this.files.size();
    }

    int parsed() {
        int parsed = 0;
        for (Slot<V> slot : this.slots.values()) {
            if (slot.value != null) {
                parsed++;
            }
        }
        return parsed;
    }

    Iterable<ResourceLocation> sample(int count) {
        return this.files.stream().sorted().limit(count).toList();
    }
}
