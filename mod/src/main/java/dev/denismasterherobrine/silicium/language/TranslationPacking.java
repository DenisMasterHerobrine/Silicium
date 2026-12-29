package dev.denismasterherobrine.silicium.language;

import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.language.ClientLanguageAccess;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Packs the selected language's texts once resources are loaded and every mod has added its own.
public final class TranslationPacking {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int CHECK_SECONDS = 30;
    private static final int MAX_UNPACKED = 3;

    private static WeakReference<Map<String, String>> left = new WeakReference<>(null);
    private static int unpacked;
    private static volatile String state = "not packed";

    private TranslationPacking() {
    }

    // On the render thread, while no resources are loading.
    public static void tick(Minecraft minecraft) {
        if (!active() || !(Language.getInstance() instanceof ClientLanguage language) || !(language instanceof ClientLanguageAccess access)) {
            return;
        }
        Map<String, String> texts = access.silicium$storage();
        if (texts == null || texts == left.get() || texts instanceof PackedTranslations packed && !packed.unpacked()) {
            return;
        }
        left = new WeakReference<>(texts);
        if (texts instanceof PackedTranslations && ++unpacked > MAX_UNPACKED) {
            state = "not packed: a mod keeps changing the texts";
            return;
        }
        PackedTranslations packed = PackedTranslations.pack(texts);
        if (packed == null) {
            return;
        }
        install(language, access, packed);
        state = "packed";
        watch(minecraft, new WeakReference<>(language), new WeakReference<>(texts), new WeakReference<>(packed), fullCollections());
    }

    private static void install(ClientLanguage language, ClientLanguageAccess access, Map<String, String> texts) {
        access.silicium$setStorage(texts);
        //? if <26.2 {
        // The loader keeps the map too.
        dev.denismasterherobrine.silicium.mixin.language.I18nAccess.silicium$setLanguage(language);
        //?}
    }

    // A map that outlives full collections is still used by a mod, which may write to it: then it goes back in place.
    private static void watch(Minecraft minecraft, WeakReference<ClientLanguage> language, WeakReference<Map<String, String>> original,
                              WeakReference<PackedTranslations> packed, long collections) {
        Background.schedule(() -> {
            if (original.get() == null) {
                state = "packed, original collected";
            } else if (fullCollections() < collections + 2) {
                watch(minecraft, language, original, packed, collections);
            } else {
                minecraft.execute(() -> restore(language.get(), original.get(), packed.get()));
            }
        }, CHECK_SECONDS, TimeUnit.SECONDS);
    }

    private static void restore(ClientLanguage language, Map<String, String> original, PackedTranslations packed) {
        if (language == null || original == null || packed == null || packed.unpacked()
                || !(language instanceof ClientLanguageAccess access) || access.silicium$storage() != packed) {
            return;
        }
        left = new WeakReference<>(original);
        install(language, access, original);
        state = "not packed: another mod keeps the original texts";
        LOGGER.info("[Silicium] The translations stay as they were: another mod keeps the original map");
    }

    private static long fullCollections() {
        long count = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            String name = gc.getName().toLowerCase(Locale.ROOT);
            if (!name.contains("young") && !name.contains("minor") && !name.contains("scavenge") && !name.contains("parnew") && !name.equals("copy")) {
                count += Math.max(0, gc.getCollectionCount());
            }
        }
        return count;
    }

    // Without its mixins, naming ClientLanguageAccess crashes the game: always ask this first.
    private static boolean active() {
        return SiliciumBootstrap.mixinsApplied(Feature.COMPACT_TRANSLATIONS) && FeatureManager.isEnabled(Feature.COMPACT_TRANSLATIONS);
    }

    static PackedTranslations current() {
        return active() && Language.getInstance() instanceof ClientLanguageAccess access && access.silicium$storage() instanceof PackedTranslations packed
                && !packed.unpacked() ? packed : null;
    }

    static String state() {
        return state;
    }
}
