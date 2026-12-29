package dev.denismasterherobrine.silicium.language;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.locale.Language;

// Packs the loaded language (plus texts chosen to be difficult) and compares every answer with an ordinary map's.
public final class TranslationSelfTest {
    private TranslationSelfTest() {
    }

    public static void addFigures(Map<String, Object> result) {
        PackedTranslations packed = TranslationPacking.current();
        result.put("translations", TranslationPacking.state());
        result.put("translationsPacked", packed != null ? packed.size() : 0);
        result.put("translationsPackedBytes", packed != null ? packed.bytes() : 0);
    }

    public static List<String> run() {
        PackedTranslations loaded = TranslationPacking.current();
        if (!FeatureManager.isEnabled(Feature.COMPACT_TRANSLATIONS) || loaded == null) {
            return List.of("translations: " + TranslationPacking.state());
        }
        Map<String, String> plain = new HashMap<>();
        for (Map.Entry<String, String> entry : loaded.entrySet()) {
            plain.put(entry.getKey(), entry.getValue());
        }
        int differ = plain.size() == loaded.size() ? 0 : 1;
        differ += compare(plain, loaded);
        Language language = Language.getInstance();
        for (Map.Entry<String, String> entry : plain.entrySet()) {
            if (!entry.getValue().equals(language.getOrDefault(entry.getKey()))) {
                differ++;
            }
        }
        Map<String, String> difficult = new HashMap<>(plain);
        difficult.put("", "empty key");
        difficult.put("silicium.empty", "");
        difficult.put("silicium.\u043a\u043b\u044e\u0447", "\u0437\u043d\u0430\u0447\u0435\u043d\u0438\u0435");
        difficult.put("silicium.emoji.\ud83d\ude00", "\ud83d\ude00 \u4e2d\u6587");
        difficult.put("silicium.half", "a\ud83d");
        difficult.put("silicium.half2", "\ude00");
        difficult.put("half\ud83d", "key");
        difficult.put("silicium.long", "x\u00e9".repeat(20000));
        difficult.put("silicium.zero", "a\0b");
        PackedTranslations changed = PackedTranslations.pack(difficult);
        differ += compare(difficult, changed);
        for (Map<String, String> map : List.of(difficult, changed)) {
            map.put("silicium.added", "later");
            map.remove("silicium.long");
            map.putAll(Map.of("silicium.empty", "filled"));
            map.entrySet().removeIf(entry -> entry.getKey().endsWith("e"));
            map.replaceAll((key, text) -> key.startsWith("block.") ? text + "!" : text);
        }
        differ += compare(difficult, changed);
        PackedTranslations iterated = PackedTranslations.pack(difficult);
        for (Map<String, String> map : List.of(difficult, iterated)) {
            map.values().removeIf(text -> text.length() % 3 == 0);
        }
        differ += compare(difficult, iterated);
        return List.of(String.format(Locale.ROOT, "translations: %d texts in %.1f MB (%s), %d answers differ from an ordinary map",
                loaded.size(), loaded.bytes() / 1048576.0, TranslationPacking.state(), differ));
    }

    private static int compare(Map<String, String> expected, Map<String, String> actual) {
        int differ = expected.size() == actual.size() ? 0 : 1;
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            String key = entry.getKey();
            if (!entry.getValue().equals(actual.get(key)) || !actual.containsKey(key)) {
                differ++;
            }
            String missing = key + "~";
            if (!expected.containsKey(missing) && (actual.containsKey(missing) || actual.getOrDefault(missing, missing) != missing)) {
                differ++;
            }
        }
        Map<String, String> listed = new HashMap<>();
        for (Map.Entry<String, String> entry : actual.entrySet()) {
            listed.put(entry.getKey(), entry.getValue());
        }
        return listed.equals(expected) ? differ : differ + 1;
    }
}
