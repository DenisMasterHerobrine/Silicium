package dev.denismasterherobrine.silicium.search;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

// The texts of one search index, packed into a few large strings and searched by scanning them.
public final class TextIndex {
    private static final int BLOCK = 1 << 16;
    private static final char END = '\0';
    private static final AtomicLong TEXTS = new AtomicLong();
    private static final AtomicLong CHARACTERS = new AtomicLong();

    // Set while the self-test builds vanilla's own index to compare with.
    static final ThreadLocal<Boolean> VANILLA = ThreadLocal.withInitial(() -> false);

    private final List<String> blocks = new ArrayList<>();
    private final IntArrayList firstTexts = new IntArrayList();
    private final IntArrayList starts = new IntArrayList();
    private StringBuilder open = new StringBuilder();
    // Texts containing the separator, by index.
    private IntArrayList oddIndexes;
    private List<String> oddTexts;

    public void add(String text) {
        int index = this.starts.size();
        if (text.indexOf(END) >= 0) {
            if (this.oddTexts == null) {
                this.oddTexts = new ArrayList<>();
                this.oddIndexes = new IntArrayList();
            }
            this.oddIndexes.add(index);
            this.oddTexts.add(text);
            text = "";
        }
        if (this.open.length() > 0 && this.open.length() + text.length() >= BLOCK) {
            this.seal();
        }
        if (this.open.length() == 0) {
            this.firstTexts.add(index);
        }
        this.starts.add(this.open.length());
        this.open.append(text).append(END);
        TEXTS.incrementAndGet();
        CHARACTERS.addAndGet(text.length());
    }

    private void seal() {
        this.blocks.add(this.open.toString());
        this.open = new StringBuilder();
    }

    public void finish() {
        if (this.open.length() > 0) {
            this.seal();
        }
        this.starts.trim();
        this.firstTexts.trim();
    }

    // Indexes of the texts containing the query, ascending.
    public int[] search(String query) {
        if (this.open.length() > 0) {
            this.finish();
        }
        int count = this.starts.size();
        if (query.isEmpty()) {
            int[] all = new int[count];
            Arrays.setAll(all, i -> i);
            return all;
        }
        IntArrayList found = new IntArrayList();
        if (query.indexOf(END) < 0) {
            int[] start = this.starts.elements();
            for (int b = 0; b < this.blocks.size(); b++) {
                String block = this.blocks.get(b);
                int first = this.firstTexts.getInt(b);
                int end = b + 1 < this.blocks.size() ? this.firstTexts.getInt(b + 1) : count;
                for (int at = block.indexOf(query); at >= 0;) {
                    int slot = Arrays.binarySearch(start, first, end, at);
                    int text = slot >= 0 ? slot : -slot - 2;
                    found.add(text);
                    first = text + 1;
                    at = first < end ? block.indexOf(query, start[first]) : -1;
                }
            }
        }
        if (this.oddTexts != null) {
            for (int i = 0; i < this.oddTexts.size(); i++) {
                if (this.oddTexts.get(i).contains(query)) {
                    found.add(this.oddIndexes.getInt(i));
                }
            }
        }
        int[] indexes = found.toIntArray();
        Arrays.sort(indexes);
        return indexes;
    }

    public static boolean vanilla() {
        return VANILLA.get();
    }

    public static long texts() {
        return TEXTS.get();
    }

    public static long characters() {
        return CHARACTERS.get();
    }
}
