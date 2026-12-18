package dev.denismasterherobrine.silicium.vertex;

import java.util.Arrays;

final class QuadCodec {
    static final int INTS = 32;
    static final int MAX_ENCODED = 96;
    private static final byte[] INDEX_BITS = new byte[INTS + 1];

    static {
        for (int n = 2; n <= INTS; n++) {
            INDEX_BITS[n] = (byte) (32 - Integer.numberOfLeadingZeros(n - 1));
        }
    }

    private QuadCodec() {
    }

    static final class Dictionary {
        final int[] values;
        private final int[] keys;
        private final int[] slots;
        private final int mask;

        Dictionary(int[] values) {
            this.values = values;
            int capacity = Integer.highestOneBit(Math.max(4, values.length * 2)) << 1;
            this.keys = new int[capacity];
            this.slots = new int[capacity];
            this.mask = capacity - 1;
            for (int i = 0; i < values.length; i++) {
                int slot = mix(values[i]) & this.mask;
                while (this.slots[slot] != 0) {
                    slot = (slot + 1) & this.mask;
                }
                this.keys[slot] = values[i];
                this.slots[slot] = i + 1;
            }
        }

        int indexOf(int value) {
            int slot = mix(value) & this.mask;
            while (true) {
                int index = this.slots[slot];
                if (index == 0) {
                    return -1;
                }
                if (this.keys[slot] == value) {
                    return index - 1;
                }
                slot = (slot + 1) & this.mask;
            }
        }

        private static int mix(int value) {
            int h = value * 0x9E3779B9;
            return h ^ (h >>> 15);
        }
    }

    static int encode(int[] vertices, Dictionary dictionary, byte[] out, int pos, int[] scratch, byte[] indices) {
        int n = 0;
        for (int i = 0; i < INTS; i++) {
            int value = vertices[i];
            int j = 0;
            while (j < n && scratch[j] != value) {
                j++;
            }
            if (j == n) {
                scratch[n++] = value;
            }
            indices[i] = (byte) j;
        }
        int bits = INDEX_BITS[n];
        int maskBytes = (n + 7) >>> 3;
        int size = 1 + maskBytes + (INTS * bits + 7) / 8;
        for (int j = 0; j < n; j++) {
            size += dictionary.indexOf(scratch[j]) >= 0 ? 1 : 4;
        }
        if (size > MAX_ENCODED || pos + size > out.length) {
            return -1;
        }

        out[pos] = (byte) n;
        int maskStart = pos + 1;
        Arrays.fill(out, maskStart, maskStart + maskBytes, (byte) 0);
        int p = maskStart + maskBytes;
        for (int j = 0; j < n; j++) {
            int value = scratch[j];
            int reference = dictionary.indexOf(value);
            if (reference >= 0) {
                out[maskStart + (j >>> 3)] |= (byte) (1 << (j & 7));
                out[p++] = (byte) reference;
            } else {
                out[p] = (byte) value;
                out[p + 1] = (byte) (value >>> 8);
                out[p + 2] = (byte) (value >>> 16);
                out[p + 3] = (byte) (value >>> 24);
                p += 4;
            }
        }
        if (bits > 0) {
            long accumulator = 0;
            int pending = 0;
            for (int i = 0; i < INTS; i++) {
                accumulator |= (long) indices[i] << pending;
                pending += bits;
                while (pending >= 8) {
                    out[p++] = (byte) accumulator;
                    accumulator >>>= 8;
                    pending -= 8;
                }
            }
            if (pending > 0) {
                out[p++] = (byte) accumulator;
            }
        }
        return p;
    }

    static int[] decode(byte[] data, int pos, int[] dictionary) {
        int[] out = new int[INTS];
        decodeInto(data, pos, dictionary, new int[INTS], out);
        return out;
    }

    static void decodeInto(byte[] data, int pos, int[] dictionary, int[] values, int[] out) {
        int n = data[pos] & 0xFF;
        int maskStart = pos + 1;
        int p = maskStart + ((n + 7) >>> 3);
        for (int j = 0; j < n; j++) {
            if ((data[maskStart + (j >>> 3)] >>> (j & 7) & 1) != 0) {
                values[j] = dictionary[data[p++] & 0xFF];
            } else {
                values[j] = (data[p] & 0xFF) | (data[p + 1] & 0xFF) << 8 | (data[p + 2] & 0xFF) << 16 | data[p + 3] << 24;
                p += 4;
            }
        }
        int bits = INDEX_BITS[n];
        if (bits == 0) {
            Arrays.fill(out, values[0]);
            return;
        }
        int mask = (1 << bits) - 1;
        long accumulator = 0;
        int available = 0;
        for (int i = 0; i < INTS; i++) {
            while (available < bits) {
                accumulator |= (long) (data[p++] & 0xFF) << available;
                available += 8;
            }
            out[i] = values[(int) accumulator & mask];
            accumulator >>>= bits;
            available -= bits;
        }
    }
}
