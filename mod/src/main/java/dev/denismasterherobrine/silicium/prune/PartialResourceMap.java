package dev.denismasterherobrine.silicium.prune;

import com.google.common.collect.Iterables;
import com.google.common.collect.Iterators;
import com.google.common.collect.Sets;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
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
//? if bakery {
import dev.denismasterherobrine.silicium.model.ReleasableResourceMap;
//?}

// The complete map to whoever uses it: whatever counts or goes through the entries has the rest parsed first.
public final class PartialResourceMap<V> extends AbstractMap<ResourceLocation, V> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private final String what;
    private volatile Map<ResourceLocation, V> parsed;
    private final Set<ResourceLocation> unparsed;
    private final Function<ResourceLocation, V> loader;
    private final Consumer<ResourceLocation> onDemand;
    private final Set<ResourceLocation> watched = ConcurrentHashMap.newKeySet();
    private final Set<ResourceLocation> asked = ConcurrentHashMap.newKeySet();
    private final Map<ResourceLocation, V> extra = new ConcurrentHashMap<>();
    private final Set<ResourceLocation> broken = ConcurrentHashMap.newKeySet();
    private volatile boolean complete;

    PartialResourceMap(String what, Map<ResourceLocation, V> parsed, Set<ResourceLocation> unparsed, Set<ResourceLocation> remembered,
                       Function<ResourceLocation, V> loader, Consumer<ResourceLocation> onDemand) {
        this.what = what;
        this.parsed = parsed;
        // Another mod may have added its own version of such a file already: every key must be in one place only.
        this.unparsed = new HashSet<>(unparsed);
        this.unparsed.removeIf(parsed::containsKey);
        this.complete = this.unparsed.isEmpty();
        this.loader = loader;
        this.onDemand = onDemand;
        this.watched.addAll(remembered);
    }

    // brokenFile: what the map holds for a file that cannot be read (such a map has an entry for every file).
    public int forgetResources(Supplier<Set<ResourceLocation>> listing, V brokenFile) {
        Map<ResourceLocation, V> map = this.parsed;
        if (!readsOnDemand(map)) {
            return 0;
        }
        this.parsed = new OnDemandFiles<>(map.keySet(), file -> {
            V value = this.loader.apply(file);
            return value != null ? value : brokenFile;
        }, listing);
        return map.size();
    }

    static boolean readsOnDemand(Map<?, ?> map) {
        return map.getClass().getName().equals("com.google.common.collect.Maps$AsMapView");
    }

    // An unparsed file, parsed now; null if there is none or it is broken.
    private V load(Object key) {
        if (!(key instanceof ResourceLocation location) || !this.unparsed.contains(location)) {
            return null;
        }
        V value = this.extra.get(location);
        if (value != null || this.complete || this.broken.contains(location)) {
            return value;
        }
        value = this.loader.apply(location);
        if (value == null) {
            this.broken.add(location);
            return null;
        }
        V raced = this.extra.putIfAbsent(location, value);
        return raced != null ? raced : value;
    }

    private void parseRest() {
        if (this.complete) {
            return;
        }
        synchronized (this) {
            if (this.complete) {
                return;
            }
            long start = System.nanoTime();
            List<ResourceLocation> rest = new ArrayList<>(this.unparsed);
            rest.removeIf(location -> this.extra.containsKey(location) || this.broken.contains(location));
            rest.parallelStream().forEach(this::load);
            this.complete = true;
            LOGGER.info("[Silicium] Asset pruning: something goes through all {} files, so the {} left unparsed were parsed after all ({} ms)",
                    this.what, rest.size(), (System.nanoTime() - start) / 1_000_000L);
        }
    }

    @Override
    public V get(Object key) {
        V value = this.parsed.get(key);
        if (value != null) {
            if (!this.watched.isEmpty() && key instanceof ResourceLocation location && this.watched.remove(location)) {
                this.onDemand.accept(location);
            }
            return value;
        }
        value = this.load(key);
        if (value != null && this.asked.add((ResourceLocation) key)) {
            this.onDemand.accept((ResourceLocation) key);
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
        return this.parsed.containsKey(key) || this.load(key) != null;
    }

    // Exactly as many as entrySet() has: fastutil's putAll asks for the size first and then copies only that many entries.
    @Override
    public int size() {
        this.parseRest();
        return this.parsed.size() + this.extra.size();
    }

    @Override
    public boolean isEmpty() {
        return this.parsed.isEmpty() && this.size() == 0;
    }

    @Override
    public Set<ResourceLocation> keySet() {
        // Since 1.21.4 the game itself asks for all names, only to log those nothing uses.
        //? if >=1.21.4 {
        /*return new View<>(this.parsed.keySet(), Sets.difference(this.unparsed, this.broken)) {
        *///?} else {
        this.parseRest();
        return new View<>(this.parsed.keySet(), this.extra.keySet()) {
        //?}
            @Override
            public boolean contains(Object o) {
                return PartialResourceMap.this.containsKey(o);
            }
        };
    }

    @Override
    public Set<Entry<ResourceLocation, V>> entrySet() {
        this.parseRest();
        return new View<>(this.parsed.entrySet(), this.extra.entrySet());
    }

    private static class View<T> extends AbstractSet<T> {
        private final Set<T> first;
        private final Set<T> second;

        View(Set<T> first, Set<T> second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public Iterator<T> iterator() {
            return Iterators.unmodifiableIterator(Iterators.concat(this.first.iterator(), this.second.iterator()));
        }

        @Override
        public int size() {
            return this.first.size() + this.second.size();
        }
    }

    // Without parsing anything more.
    public Iterable<Entry<ResourceLocation, V>> parsedEntries() {
        return Iterables.concat(this.parsed.entrySet(), this.extra.entrySet());
    }

    public static <V> Iterable<Entry<ResourceLocation, V>> parsedEntries(Map<ResourceLocation, V> map) {
        //? if bakery {
        if (map instanceof ReleasableResourceMap<V> releasable) {
            map = releasable.loadedMap();
        }
        //?}
        if (map instanceof PartialResourceMap<V> partial) {
            return partial.parsedEntries();
        }
        return map != null ? map.entrySet() : Set.of();
    }

    // For reports: size() would parse the rest.
    public static int parsedCount(Map<?, ?> map) {
        //? if bakery {
        if (map instanceof ReleasableResourceMap<?> releasable) {
            map = releasable.loadedMap();
        }
        //?}
        if (map instanceof PartialResourceMap<?> partial) {
            return partial.parsed.size() + partial.extra.size();
        }
        return map != null ? map.size() : 0;
    }
}
