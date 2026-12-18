package dev.denismasterherobrine.silicium.model;

import java.util.AbstractMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

public final class ReleasableResourceMap<V> extends AbstractMap<ResourceLocation, V> {
    private static final int RECENT = 256;

    private volatile Map<ResourceLocation, V> loaded;
    private final Function<ResourceLocation, V> reload;
    private final Predicate<ResourceLocation> exists;
    private final Map<ResourceLocation, V> recent = new LinkedHashMap<>(RECENT, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ResourceLocation, V> eldest) {
            return size() > RECENT;
        }
    };

    public ReleasableResourceMap(Map<ResourceLocation, V> loaded, Function<ResourceLocation, V> reload, Predicate<ResourceLocation> exists) {
        this.loaded = loaded;
        this.reload = reload;
        this.exists = exists;
    }

    public int release() {
        Map<ResourceLocation, V> map = this.loaded;
        if (map == null) {
            return -1;
        }
        this.loaded = null;
        return map.size();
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
        synchronized (this.recent) {
            if (this.recent.containsKey(location)) {
                return this.recent.get(location);
            }
        }
        V value = this.reload.apply(location);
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
        return key instanceof ResourceLocation location && this.exists.test(location);
    }

    @Override
    public int size() {
        Map<ResourceLocation, V> map = this.loaded;
        return map != null ? map.size() : 0;
    }

    @Override
    public Set<Entry<ResourceLocation, V>> entrySet() {
        Map<ResourceLocation, V> map = this.loaded;
        return map != null ? map.entrySet() : Set.of();
    }
}
