package dev.denismasterherobrine.silicium.intern;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

public final class ValueInterner {
    private final Map<Long, Object> canonical = new ConcurrentHashMap<>();
    private final LongAdder seen = new LongAdder();
    private final LongAdder shared = new LongAdder();

    public Object intern(long key, Object value) {
        this.seen.increment();
        Object existing = this.canonical.putIfAbsent(key, value);
        if (existing == null) {
            return value;
        }
        this.shared.increment();
        return existing;
    }

    public int clear() {
        int size = this.canonical.size();
        this.canonical.clear();
        return size;
    }

    public long seen() {
        return this.seen.sum();
    }

    public long shared() {
        return this.shared.sum();
    }
}
