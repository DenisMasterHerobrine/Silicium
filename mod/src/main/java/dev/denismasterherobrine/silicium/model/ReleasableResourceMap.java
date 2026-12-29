package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.prune.PartialResourceMap;
import java.lang.ref.SoftReference;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ReleasableResourceMap<V> extends AbstractMap<ResourceLocation, V> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int RECENT = 256;

    // Reads the files again once the map was released.
    public interface Source<V> {
        // Null if the file does not exist or is broken.
        V read(ResourceLocation file);

        boolean exists(ResourceLocation file);

        Set<ResourceLocation> files();

        // Something asked for a released file.
        void askedAgain();
    }

    private volatile Map<ResourceLocation, V> loaded;
    private final Source<V> source;
    // Entries no file has: reading again cannot bring them back.
    private final Map<ResourceLocation, V> kept;
    private final BiConsumer<ResourceLocation, V> onHandOut;
    private final Object readAllLock = new Object();
    private volatile SoftReference<Map<ResourceLocation, V>> all = new SoftReference<>(null);
    private final Map<ResourceLocation, V> recent = new LinkedHashMap<>(RECENT, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ResourceLocation, V> eldest) {
            return size() > RECENT;
        }
    };

    // onHandOut is told every entry something takes out while going through the loaded map; null if nobody wants to know.
    public ReleasableResourceMap(Map<ResourceLocation, V> loaded, Source<V> source, BiConsumer<ResourceLocation, V> onHandOut) {
        this.loaded = loaded;
        this.source = source;
        this.kept = Map.of();
        this.onHandOut = onHandOut;
    }

    // A map that is released from the start.
    ReleasableResourceMap(Source<V> source, Map<ResourceLocation, V> kept) {
        this.source = source;
        this.kept = kept;
        this.onHandOut = null;
    }

    public int release() {
        Map<ResourceLocation, V> map = this.loaded;
        if (map == null) {
            return -1;
        }
        this.loaded = null;
        return PartialResourceMap.parsedCount(map);
    }

    public Map<ResourceLocation, V> loadedMap() {
        return this.loaded;
    }

    public void wrapLoaded(java.util.function.UnaryOperator<Map<ResourceLocation, V>> wrapper) {
        Map<ResourceLocation, V> map = this.loaded;
        if (map != null) {
            this.loaded = wrapper.apply(map);
        }
    }

    public boolean isReleased() {
        return this.loaded == null;
    }

    public int clearRecent() {
        if (this.loaded != null) {
            return 0;
        }
        this.all = new SoftReference<>(null);
        synchronized (this.recent) {
            int count = this.recent.size();
            this.recent.clear();
            return count;
        }
    }

    @Override
    public V get(Object key) {
        Map<ResourceLocation, V> map = this.loaded;
        if (map != null) {
            return map.get(key);
        }
        if (!(key instanceof ResourceLocation location)) {
            return null;
        }
        V own = this.kept.get(location);
        if (own != null) {
            return own;
        }
        synchronized (this.recent) {
            if (this.recent.containsKey(location)) {
                return this.recent.get(location);
            }
        }
        V value = null;
        if (this.source.exists(location)) {
            this.source.askedAgain();
            value = this.source.read(location);
        }
        synchronized (this.recent) {
            this.recent.put(location, value);
        }
        return value;
    }

    @Override
    public V getOrDefault(Object key, V defaultValue) {
        V value = this.get(key);
        return value != null ? value : defaultValue;
    }

    @Override
    public boolean containsKey(Object key) {
        Map<ResourceLocation, V> map = this.loaded;
        if (map != null) {
            return map.containsKey(key);
        }
        return key instanceof ResourceLocation location && (this.kept.containsKey(location) || this.source.exists(location));
    }

    @Override
    public int size() {
        Map<ResourceLocation, V> map = this.loaded;
        return map != null ? map.size() : this.readAll().size();
    }

    @Override
    public Set<ResourceLocation> keySet() {
        Map<ResourceLocation, V> map = this.loaded;
        return map != null ? map.keySet() : this.readAll().keySet();
    }

    @Override
    public Set<Entry<ResourceLocation, V>> entrySet() {
        Map<ResourceLocation, V> map = this.loaded;
        if (map == null) {
            return this.readAll().entrySet();
        }
        return this.onHandOut == null ? map.entrySet() : new HandedOut<>(map.entrySet(), this.onHandOut);
    }

    // Released, but a mod kept the map and goes through it: an empty map would lose everything without a word.
    private Map<ResourceLocation, V> readAll() {
        Map<ResourceLocation, V> map = this.all.get();
        if (map != null) {
            return map;
        }
        synchronized (this.readAllLock) {
            map = this.all.get();
            if (map == null) {
                long start = System.nanoTime();
                this.source.askedAgain();
                Map<ResourceLocation, V> read = new ConcurrentHashMap<>();
                this.source.files().parallelStream().forEach(file -> {
                    V value = this.source.read(file);
                    if (value != null) {
                        read.put(file, value);
                    }
                });
                read.putAll(this.kept);
                map = Collections.unmodifiableMap(read);
                this.all = new SoftReference<>(map);
                LOGGER.info("[Silicium] Something goes through all {} released files: they were read again ({} ms)", map.size(),
                        (System.nanoTime() - start) / 1_000_000L);
            }
            return map;
        }
    }

    private static final class HandedOut<V> extends AbstractSet<Entry<ResourceLocation, V>> {
        private final Set<Entry<ResourceLocation, V>> entries;
        private final BiConsumer<ResourceLocation, V> onHandOut;

        HandedOut(Set<Entry<ResourceLocation, V>> entries, BiConsumer<ResourceLocation, V> onHandOut) {
            this.entries = entries;
            this.onHandOut = onHandOut;
        }

        @Override
        public Iterator<Entry<ResourceLocation, V>> iterator() {
            Iterator<Entry<ResourceLocation, V>> iterator = this.entries.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public Entry<ResourceLocation, V> next() {
                    Entry<ResourceLocation, V> entry = iterator.next();
                    HandedOut.this.onHandOut.accept(entry.getKey(), entry.getValue());
                    return entry;
                }
            };
        }

        @Override
        public int size() {
            return this.entries.size();
        }
    }
}
