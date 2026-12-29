package dev.denismasterherobrine.silicium.core;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;

final class MixinExtensions {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private MixinExtensions() {
    }

    @SuppressWarnings("unchecked")
    static boolean register(SiliciumExtension extension) {
        try {
            Object transformer = MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
            if (!(transformer instanceof IMixinTransformer mixinTransformer)
                    || !(mixinTransformer.getExtensions() instanceof Extensions extensions)) {
                LOGGER.warn("[Silicium] Mixin transformer unavailable; {} not registered", extension.getClass().getSimpleName());
                return false;
            }
            extensions.add(extension);
            Field activeField = Extensions.class.getDeclaredField("activeExtensions");
            activeField.setAccessible(true);
            List<IExtension> active = new ArrayList<>((List<IExtension>) activeField.get(extensions));
            if (!active.contains(extension)) {
                // Keep Mixin's own class checker last, it validates the final bytecode.
                int index = active.size();
                for (int i = 0; i < active.size(); i++) {
                    if (active.get(i).getClass().getName().endsWith("ExtensionCheckClass")) {
                        index = i;
                        break;
                    }
                }
                active.add(index, extension);
                activeField.set(extensions, Collections.unmodifiableList(active));
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[Silicium] Could not register Mixin extension {}", extension.getClass().getSimpleName(), e);
            return false;
        }
    }
}
