package dev.denismasterherobrine.silicium.compat.kubejsstudio;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import com.google.gson.internal.Streams;
import com.google.gson.stream.JsonWriter;
import dev.denismasterherobrine.silicium.core.Background;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.resources.ResourceLocation;

public final class PackedJson extends AbstractMap<ResourceLocation, JsonElement> {
    private static final int BLOCK_BYTES = 128 << 10;

    private static final class Block {
        private volatile byte[] text;
        private volatile byte[] packed;
        private final int length;

        Block(byte[] text) {
            this.text = text;
            this.length = text.length;
        }

        void pack() {
            byte[] raw = this.text;
            if (raw == null) {
                return;
            }
            Deflater deflater = new Deflater(6, true);
            try {
                deflater.setInput(raw);
                deflater.finish();
                byte[] out = new byte[raw.length + 64];
                int length = 0;
                while (!deflater.finished()) {
                    if (length == out.length) {
                        out = Arrays.copyOf(out, length * 2);
                    }
                    length += deflater.deflate(out, length, out.length - length);
                }
                this.packed = Arrays.copyOf(out, length);
                this.text = null;
            } finally {
                deflater.end();
            }
        }

        byte[] text() {
            byte[] raw = this.text;
            if (raw != null) {
                return raw;
            }
            Inflater inflater = new Inflater(true);
            try {
                inflater.setInput(this.packed);
                byte[] out = new byte[this.length];
                int length = 0;
                while (length < out.length) {
                    int read = inflater.inflate(out, length, out.length - length);
                    if (read == 0) {
                        throw new IllegalStateException("JSON block is truncated");
                    }
                    length += read;
                }
                return out;
            } catch (DataFormatException e) {
                throw new IllegalStateException(e);
            } finally {
                inflater.end();
            }
        }
    }

    private final Map<ResourceLocation, Integer> index;
    private final Block[] blocks;
    private final int[] block;
    private final int[] start;
    private final int[] length;

    private PackedJson(Map<ResourceLocation, Integer> index, Block[] blocks, int[] block, int[] start, int[] length) {
        this.index = index;
        this.blocks = blocks;
        this.block = block;
        this.start = start;
        this.length = length;
    }

    public static PackedJson of(Map<ResourceLocation, JsonElement> map) {
        int size = map.size();
        Map<ResourceLocation, Integer> index = HashMap.newHashMap(size);
        int[] block = new int[size];
        int[] start = new int[size];
        int[] length = new int[size];
        List<Block> blocks = new ArrayList<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(BLOCK_BYTES + (16 << 10));
        Writer text = new OutputStreamWriter(bytes, StandardCharsets.UTF_8);
        int entry = 0;
        try {
            for (Map.Entry<ResourceLocation, JsonElement> e : map.entrySet()) {
                if (entry == size) {
                    throw new IllegalStateException("the map grew while it was read");
                }
                block[entry] = blocks.size();
                start[entry] = bytes.size();
                JsonWriter writer = new JsonWriter(text);
                writer.setLenient(true);
                Streams.write(e.getValue() != null ? e.getValue() : JsonNull.INSTANCE, writer);
                writer.flush();
                length[entry] = bytes.size() - start[entry];
                index.put(e.getKey(), entry++);
                if (bytes.size() >= BLOCK_BYTES) {
                    blocks.add(new Block(bytes.toByteArray()));
                    bytes.reset();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (bytes.size() > 0) {
            blocks.add(new Block(bytes.toByteArray()));
        }
        Block[] all = blocks.toArray(new Block[0]);
        Background.execute(() -> {
            for (Block b : all) {
                b.pack();
            }
        });
        return new PackedJson(index, all, block, start, length);
    }

    private JsonElement parse(int entry) {
        byte[] text = this.blocks[this.block[entry]].text();
        return JsonParser.parseString(new String(text, this.start[entry], this.length[entry], StandardCharsets.UTF_8));
    }

    @Override
    public JsonElement get(Object key) {
        Integer entry = this.index.get(key);
        return entry != null ? this.parse(entry) : null;
    }

    @Override
    public boolean containsKey(Object key) {
        return this.index.containsKey(key);
    }

    @Override
    public Set<ResourceLocation> keySet() {
        return java.util.Collections.unmodifiableSet(this.index.keySet());
    }

    @Override
    public int size() {
        return this.index.size();
    }

    @Override
    public Set<Entry<ResourceLocation, JsonElement>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Entry<ResourceLocation, JsonElement>> iterator() {
                Iterator<Entry<ResourceLocation, Integer>> keys = PackedJson.this.index.entrySet().iterator();
                return new Iterator<>() {
                    @Override
                    public boolean hasNext() {
                        return keys.hasNext();
                    }

                    @Override
                    public Entry<ResourceLocation, JsonElement> next() {
                        Entry<ResourceLocation, Integer> e = keys.next();
                        return Map.entry(e.getKey(), PackedJson.this.parse(e.getValue()));
                    }
                };
            }

            @Override
            public int size() {
                return PackedJson.this.size();
            }
        };
    }
}
