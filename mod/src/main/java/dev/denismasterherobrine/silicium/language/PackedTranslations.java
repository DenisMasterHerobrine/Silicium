package dev.denismasterherobrine.silicium.language;

import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedHashMap;
import com.google.common.collect.ImmutableMap;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

// A map of texts, kept as UTF-8 in one array: [key length][value length][key][value], one entry after the other.
// The first change turns it into an ordinary map.
public final class PackedTranslations extends AbstractMap<String, String> {
    private static final int MIN_ENTRIES = 256;
    private static final int RECENT = 1024;

    private record Recent(int at, String value) {
    }

    private final byte[] data;
    private final int end;
    // Position of an entry + 1, by the hash of its key.
    private final int[] table;
    private final int packed;
    // Texts UTF-8 cannot hold (halves of surrogate pairs).
    private final Map<String, String> odd;
    private final Recent[] recent = new Recent[RECENT];
    private volatile Map<String, String> plain;

    private PackedTranslations(Map<String, String> texts) {
        int capacity = Integer.highestOneBit(Math.max(4, texts.size() * 3 / 2)) * 2;
        this.table = new int[capacity];
        byte[] out = new byte[Math.max(64, texts.size() * 64)];
        int at = 0;
        int count = 0;
        Map<String, String> unpackable = new HashMap<>();
        for (Map.Entry<String, String> entry : texts.entrySet()) {
            byte[] key = encode(entry.getKey());
            byte[] value = encode(entry.getValue());
            if (key == null || value == null) {
                unpackable.put(entry.getKey(), entry.getValue());
                continue;
            }
            int needed = at + 10 + key.length + value.length;
            if (needed < 0) {
                throw new IllegalStateException("too many texts");
            }
            if (needed > out.length) {
                out = Arrays.copyOf(out, (int) Math.min(Integer.MAX_VALUE - 16, Math.max(needed, out.length * 3L / 2)));
            }
            int slot = slot(entry.getKey());
            while (this.table[slot] != 0) {
                slot = slot + 1 & capacity - 1;
            }
            this.table[slot] = at + 1;
            at = writeLength(out, writeLength(out, at, key.length), value.length);
            System.arraycopy(key, 0, out, at, key.length);
            System.arraycopy(value, 0, out, at + key.length, value.length);
            at += key.length + value.length;
            count++;
        }
        this.data = Arrays.copyOf(out, at);
        this.end = at;
        this.packed = count;
        this.odd = unpackable.isEmpty() ? Map.of() : unpackable;
    }

    // Null if the map is left alone. Maps of other kinds may do more than hold texts.
    static PackedTranslations pack(Map<String, String> texts) {
        if (texts.size() < MIN_ENTRIES || !ordinary(texts) || !FeatureManager.isEnabled(Feature.COMPACT_TRANSLATIONS)) {
            return null;
        }
        try {
            return new PackedTranslations(texts);
        } catch (RuntimeException e) {
            FeatureManager.disableAtRuntime(Feature.COMPACT_TRANSLATIONS, "packing the translations failed: " + e);
            return null;
        }
    }

    private static boolean ordinary(Map<?, ?> map) {
        Class<?> type = map.getClass();
        return map instanceof ImmutableMap || map instanceof PackedTranslations || type == HashMap.class || type == LinkedHashMap.class
                || type == ConcurrentHashMap.class || type.getName().startsWith("java.util.ImmutableCollections$");
    }

    boolean unpacked() {
        return this.plain != null;
    }

    private synchronized Map<String, String> unpack() {
        Map<String, String> map = this.plain;
        if (map == null) {
            map = new ConcurrentHashMap<>();
            for (Iterator<Entry<String, String>> entries = new Entries(); entries.hasNext(); ) {
                Entry<String, String> entry = entries.next();
                map.put(entry.getKey(), entry.getValue());
            }
            this.plain = map;
        }
        return map;
    }

    @Override
    public String put(String key, String value) {
        return this.unpack().put(key, value);
    }

    @Override
    public String remove(Object key) {
        return this.unpack().remove(key);
    }

    @Override
    public void clear() {
        this.unpack().clear();
    }

    private static byte[] encode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < text.length(); i++) {
            if (Character.isSurrogate(text.charAt(i))) {
                return new String(bytes, StandardCharsets.UTF_8).equals(text) ? bytes : null;
            }
        }
        return bytes;
    }

    private static int writeLength(byte[] out, int at, int length) {
        while (length >= 128) {
            out[at++] = (byte) (length | 128);
            length >>>= 7;
        }
        out[at++] = (byte) length;
        return at;
    }

    private int slot(String key) {
        int hash = key.hashCode() * 0x9E3779B9;
        return (hash ^ hash >>> 16) & this.table.length - 1;
    }

    // Reads one entry; the fields are only valid until the next one is read.
    private final class Cursor {
        private int next;
        private int key;
        private int keyLength;
        private int value;
        private int valueLength;

        void read(int at) {
            this.next = at;
            this.keyLength = this.length();
            this.valueLength = this.length();
            this.key = this.next;
            this.value = this.key + this.keyLength;
            this.next = this.value + this.valueLength;
        }

        private int length() {
            int length = 0;
            for (int shift = 0; ; shift += 7) {
                byte b = PackedTranslations.this.data[this.next++];
                length |= (b & 127) << shift;
                if (b >= 0) {
                    return length;
                }
            }
        }

        boolean hasKey(String wanted) {
            byte[] bytes = PackedTranslations.this.data;
            int length = wanted.length();
            if (length > this.keyLength) {
                return false;
            }
            for (int i = 0; i < length; i++) {
                char c = wanted.charAt(i);
                if (c >= 128) {
                    byte[] encoded = wanted.getBytes(StandardCharsets.UTF_8);
                    return Arrays.equals(encoded, 0, encoded.length, bytes, this.key, this.key + this.keyLength);
                }
                if (bytes[this.key + i] != c) {
                    return false;
                }
            }
            return length == this.keyLength;
        }

        String keyText() {
            return new String(PackedTranslations.this.data, this.key, this.keyLength, StandardCharsets.UTF_8);
        }

        String valueText() {
            return new String(PackedTranslations.this.data, this.value, this.valueLength, StandardCharsets.UTF_8);
        }
    }

    // The entry's position, or -1.
    private int find(String key, Cursor cursor) {
        for (int slot = this.slot(key); this.table[slot] != 0; slot = slot + 1 & this.table.length - 1) {
            int at = this.table[slot] - 1;
            cursor.read(at);
            if (cursor.hasKey(key)) {
                return at;
            }
        }
        return -1;
    }

    @Override
    public String get(Object key) {
        return this.getOrDefault(key, null);
    }

    @Override
    public String getOrDefault(Object key, String fallback) {
        if (!(key instanceof String text)) {
            return fallback;
        }
        Map<String, String> changed = this.plain;
        if (changed != null) {
            return changed.getOrDefault(text, fallback);
        }
        Cursor cursor = new Cursor();
        int at = this.find(text, cursor);
        if (at < 0) {
            return this.odd.getOrDefault(text, fallback);
        }
        // Menus ask for the same few texts in every frame.
        int slot = at * 0x9E3779B9 >>> 22;
        Recent known = this.recent[slot];
        if (known != null && known.at == at) {
            return known.value;
        }
        String value = cursor.valueText();
        this.recent[slot] = new Recent(at, value);
        return value;
    }

    @Override
    public boolean containsKey(Object key) {
        Map<String, String> changed = this.plain;
        if (changed != null) {
            return key != null && changed.containsKey(key);
        }
        return key instanceof String text && (this.find(text, new Cursor()) >= 0 || this.odd.containsKey(text));
    }

    @Override
    public int size() {
        Map<String, String> changed = this.plain;
        return changed != null ? changed.size() : this.packed + this.odd.size();
    }

    @Override
    public Set<Entry<String, String>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Entry<String, String>> iterator() {
                Map<String, String> changed = PackedTranslations.this.plain;
                return changed != null ? changed.entrySet().iterator() : new Entries();
            }

            @Override
            public int size() {
                return PackedTranslations.this.size();
            }

            @Override
            public boolean contains(Object o) {
                return o instanceof Entry<?, ?> entry && entry.getValue() != null
                        && entry.getValue().equals(PackedTranslations.this.get(entry.getKey()));
            }
        };
    }

    private final class Entries implements Iterator<Entry<String, String>> {
        private final Cursor cursor = new Cursor();
        private final Iterator<Entry<String, String>> rest = PackedTranslations.this.odd.entrySet().iterator();
        private int at;
        private String last;

        @Override
        public boolean hasNext() {
            return this.at < PackedTranslations.this.end || this.rest.hasNext();
        }

        @Override
        public Entry<String, String> next() {
            if (this.at < PackedTranslations.this.end) {
                this.cursor.read(this.at);
                this.at = this.cursor.next;
                return this.entry(this.cursor.keyText(), this.cursor.valueText());
            }
            Entry<String, String> entry = this.rest.next();
            return this.entry(entry.getKey(), entry.getValue());
        }

        private Entry<String, String> entry(String key, String value) {
            this.last = key;
            return new SimpleEntry<>(key, value) {
                @Override
                public String setValue(String value) {
                    PackedTranslations.this.put(key, value);
                    return super.setValue(value);
                }
            };
        }

        @Override
        public void remove() {
            if (this.last == null) {
                throw new IllegalStateException();
            }
            PackedTranslations.this.remove(this.last);
            this.last = null;
        }
    }

    public long bytes() {
        return this.data.length + 4L * this.table.length;
    }
}
