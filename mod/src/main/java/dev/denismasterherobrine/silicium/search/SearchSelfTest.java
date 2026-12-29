package dev.denismasterherobrine.silicium.search;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.searchtree.SuffixArray;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

// Asks vanilla's index and Silicium's the same questions.
public final class SearchSelfTest {
    private static final int TEXTS = 3000;
    private static final int QUERIES = 400;
    // Vanilla only sorts by a part of long texts, so it can miss longer queries.
    private static final int MAX_QUERY = 8;

    private SearchSelfTest() {
    }

    public static List<String> run() {
        if (!FeatureManager.isEnabled(Feature.COMPACT_SEARCH)) {
            return List.of("search: compact index not active");
        }
        List<String> texts = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (texts.size() < TEXTS) {
                texts.add(BuiltInRegistries.ITEM.getKey(item).toString());
                texts.add(item.getDescriptionId().toLowerCase(Locale.ROOT));
            }
        }
        SuffixArray<Integer> compact = build(texts);
        TextIndex.VANILLA.set(true);
        SuffixArray<Integer> vanilla;
        try {
            vanilla = build(texts);
        } finally {
            TextIndex.VANILLA.remove();
        }
        Random random = new Random(7);
        int differ = 0;
        long found = 0;
        for (int i = 0; i < QUERIES; i++) {
            String text = texts.get(random.nextInt(texts.size()));
            int from = random.nextInt(text.length());
            String query = i == 0 ? "" : i % 10 == 1 ? "zq" + i : text.substring(from, Math.min(text.length(), from + 1 + random.nextInt(MAX_QUERY)));
            List<Integer> expected = vanilla.search(query);
            found += expected.size();
            if (!expected.equals(compact.search(query))) {
                differ++;
            }
        }
        return List.of(String.format(Locale.ROOT, "search: %d queries over %d texts, %d results, %d queries differ from vanilla", QUERIES, texts.size(), found, differ));
    }

    // Every third entry is found under two texts, like items with several tooltip lines.
    private static SuffixArray<Integer> build(List<String> texts) {
        SuffixArray<Integer> index = new SuffixArray<>();
        for (int i = 0; i < texts.size(); i++) {
            index.add(i - i % 3 / 2, texts.get(i));
        }
        index.generate();
        return index;
    }
}
