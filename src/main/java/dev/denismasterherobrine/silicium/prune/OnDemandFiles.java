package dev.denismasterherobrine.silicium.prune;

import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

final class OnDemandFiles<V> extends AbstractMap<ResourceLocation, V> {
    private static final int RECENT = 512;

    private final long[] files;
    private final Function<ResourceLocation, V> loader;
    private final Supplier<Set<ResourceLocation>> listing;
    private final Map<ResourceLocation, Optional<V>> recent = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ResourceLocation, Optional<V>> eldest) {
            return size() > RECENT;
        }
    };

    OnDemandFiles(Set<ResourceLocation> files, Function<ResourceLocation, V> loader, Supplier<Set<ResourceLocation>> listing) {
        this.files = files.stream().mapToLong(OnDemandFiles::number).sorted().toArray();
        this.loader = loader;
        this.listing = listing;
    }

    static long number(ResourceLocation location) {
        return number(number(0x9E3779B97F4A7C15L, location.getNamespace()) ^ ':', location.getPath());
    }

    private static long number(long hash, String text) {
        for (int i = 0; i < text.length(); i++) {
            hash = (hash ^ text.charAt(i)) * 0xD6E8FEB86659FD93L;
            hash ^= hash >>> 32;
        }
        return hash;
    }

    @Override
    public boolean containsKey(Object key) {
        return key instanceof ResourceLocation location && Arrays.binarySearch(this.files, number(location)) >= 0;
    }

    @Override
    public V get(Object key) {
        if (!this.containsKey(key)) {
            return null;
        }
        ResourceLocation location = (ResourceLocation) key;
        synchronized (this.recent) {
            Optional<V> known = this.recent.get(location);
            if (known != null) {
                return known.orElse(null);
            }
        }
        Optional<V> value = Optional.ofNullable(this.loader.apply(location));
        synchronized (this.recent) {
            Optional<V> raced = this.recent.putIfAbsent(location, value);
            return (raced != null ? raced : value).orElse(null);
        }
    }

    @Override
    public V getOrDefault(Object key, V defaultValue) {
        V value = this.get(key);
        return value != null ? value : defaultValue;
    }

    @Override
    public int size() {
        return this.files.length;
    }

    @Override
    public boolean isEmpty() {
        return this.files.length == 0;
    }

    @Override
    public Set<Entry<ResourceLocation, V>> entrySet() {
        Map<ResourceLocation, V> all = new HashMap<>();
        for (ResourceLocation location : this.listing.get()) {
            V value = this.get(location);
            if (value != null) {
                all.put(location, value);
            }
        }
        return Collections.unmodifiableMap(all).entrySet();
    }

    @Override
    public Set<ResourceLocation> keySet() {
        Set<ResourceLocation> all = new java.util.HashSet<>(this.listing.get());
        all.removeIf(location -> !this.containsKey(location));
        return Collections.unmodifiableSet(all);
    }
}
