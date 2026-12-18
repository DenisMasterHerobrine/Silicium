package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.model.ReleasableResourceMap;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PartialResourceMap<V> extends AbstractMap<ResourceLocation, V> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private final String what;
    private volatile Map<ResourceLocation, V> parsed;
    private final Set<ResourceLocation> unparsed;
    private final Function<ResourceLocation, V> loader;
    private final Consumer<ResourceLocation> onDemand;
    private final Set<ResourceLocation> watched = ConcurrentHashMap.newKeySet();
    private final Map<ResourceLocation, V> extra = new ConcurrentHashMap<>();
    private final Set<ResourceLocation> broken = ConcurrentHashMap.newKeySet();
    private volatile Map<ResourceLocation, V> complete;

    PartialResourceMap(String what, Map<ResourceLocation, V> parsed, Set<ResourceLocation> unparsed, Set<ResourceLocation> remembered,
                       Function<ResourceLocation, V> loader, Consumer<ResourceLocation> onDemand) {
        this.what = what;
        this.parsed = parsed;
        this.unparsed = unparsed;
        this.loader = loader;
        this.onDemand = onDemand;
        this.watched.addAll(remembered);
    }

    public int forgetResources(Supplier<Set<ResourceLocation>> listing) {
        Map<ResourceLocation, V> map = this.parsed;
        if (!map.getClass().getName().equals("com.google.common.collect.Maps$AsMapView")) {
            return 0;
        }
        this.parsed = new OnDemandFiles<>(map.keySet(), this.loader, listing);
        return map.size();
    }

    @Override
    public V get(Object key) {
        V value = this.parsed.get(key);
        if (!(key instanceof ResourceLocation location)) {
            return value;
        }
        if (value != null) {
            if (!this.watched.isEmpty() && this.watched.remove(location)) {
                this.onDemand.accept(location);
            }
            return value;
        }
        if (!this.unparsed.contains(location)) {
            return null;
        }
        value = this.extra.get(location);
        if (value != null || this.broken.contains(location)) {
            return value;
        }
        value = this.loader.apply(location);
        if (value == null) {
            this.broken.add(location);
            return null;
        }
        V raced = this.extra.putIfAbsent(location, value);
        if (raced != null) {
            return raced;
        }
        this.onDemand.accept(location);
        return value;
    }

    @Override
    public V getOrDefault(Object key, V defaultValue) {
        V value = this.get(key);
        return value != null ? value : defaultValue;
    }

    @Override
    public boolean containsKey(Object key) {
        return this.get(key) != null;
    }

    @Override
    public int size() {
        Map<ResourceLocation, V> all = this.complete;
        return all != null ? all.size() : this.parsed.size() + this.extra.size();
    }

    @Override
    public boolean isEmpty() {
        return this.parsed.isEmpty() && this.unparsed.isEmpty();
    }

    @Override
    public Set<Entry<ResourceLocation, V>> entrySet() {
        return this.complete().entrySet();
    }

    private Map<ResourceLocation, V> complete() {
        Map<ResourceLocation, V> all = this.complete;
        if (all == null) {
            synchronized (this) {
                all = this.complete;
                if (all == null) {
                    long start = System.nanoTime();
                    List<ResourceLocation> rest = new ArrayList<>();
                    for (ResourceLocation location : this.unparsed) {
                        if (!this.extra.containsKey(location) && !this.broken.contains(location)) {
                            rest.add(location);
                        }
                    }
                    rest.parallelStream().forEach(location -> {
                        V value = this.loader.apply(location);
                        if (value != null) {
                            this.extra.putIfAbsent(location, value);
                        } else {
                            this.broken.add(location);
                        }
                    });
                    Map<ResourceLocation, V> merged = new HashMap<>(this.parsed);
                    merged.putAll(this.extra);
                    this.complete = all = Collections.unmodifiableMap(merged);
                    LOGGER.info("[Silicium] Asset pruning: something goes through all {} files, so the {} left unparsed were parsed after all ({} ms)",
                            this.what, rest.size(), (System.nanoTime() - start) / 1_000_000L);
                }
            }
        }
        return all;
    }

    public Iterable<Entry<ResourceLocation, V>> parsedEntries() {
        Map<ResourceLocation, V> all = this.complete;
        if (all != null) {
            return all.entrySet();
        }
        List<Entry<ResourceLocation, V>> entries = new ArrayList<>(this.parsed.size() + this.extra.size());
        entries.addAll(this.parsed.entrySet());
        entries.addAll(this.extra.entrySet());
        return entries;
    }

    public static <V> Iterable<Entry<ResourceLocation, V>> parsedEntries(Map<ResourceLocation, V> map) {
        if (map instanceof ReleasableResourceMap<V> releasable) {
            map = releasable.loadedMap();
        }
        if (map instanceof PartialResourceMap<V> partial) {
            return partial.parsedEntries();
        }
        return map != null ? map.entrySet() : Set.of();
    }
}
