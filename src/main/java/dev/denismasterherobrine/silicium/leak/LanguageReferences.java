package dev.denismasterherobrine.silicium.leak;

import java.lang.ref.WeakReference;
import net.minecraft.locale.Language;

public final class LanguageReferences {
    private static volatile WeakReference<Language> last = new WeakReference<>(null);

    private LanguageReferences() {
    }

    public static WeakReference<Language> of(Language language) {
        WeakReference<Language> ref = last;
        if (ref.get() == language) {
            return ref;
        }
        ref = new WeakReference<>(language);
        last = ref;
        return ref;
    }
}
