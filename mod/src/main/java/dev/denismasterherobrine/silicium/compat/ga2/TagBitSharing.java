package dev.denismasterherobrine.silicium.compat.ga2;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// From outside on purpose: GA2 turns its tag bit checks off if a mixin changes its methods.
public final class TagBitSharing {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private record Key(long[] bits, int hash) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key that && that.hash == this.hash && Arrays.equals(that.bits, this.bits);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private record Tags(long[] bits, Set<?> set) {
    }

    private static VarHandle bitsField;
    private static VarHandle tagsField;
    private static volatile boolean missing;

    private TagBitSharing() {
    }

    public static void init() {
        if (ModList.get().isLoaded("generatoraccelerator2")) {
            NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> share(event.getRegistryAccess()));
        }
    }

    public static void share(RegistryAccess registries) {
        if (missing || !FeatureManager.isDecided() || !FeatureManager.isEnabled(Feature.GA2_COMPAT) || !resolve()) {
            return;
        }
        long start = System.nanoTime();
        Map<Key, Tags> known = new HashMap<>();
        int[] counts = new int[2];
        registries.registries().forEach(entry -> entry.value().holders().forEach(holder -> share(holder, known, counts)));
        LOGGER.info("[Silicium] GA2: {} of {} tag sets are shared, {} distinct ({} ms)", counts[1], counts[0], known.size(),
                (System.nanoTime() - start) / 1_000_000);
    }

    private static void share(Holder.Reference<?> holder, Map<Key, Tags> known, int[] counts) {
        if (!((Object) bitsField.get(holder) instanceof long[] bits) || bits.length == 0 || !((Object) tagsField.get(holder) instanceof Set<?> set)) {
            return;
        }
        counts[0]++;
        Tags same = known.putIfAbsent(new Key(bits, Arrays.hashCode(bits)), new Tags(bits, set));
        if (same != null && same.set().size() == set.size()) {
            bitsField.set(holder, same.bits());
            tagsField.set(holder, same.set());
            counts[1]++;
        }
    }

    private static synchronized boolean resolve() {
        if (tagsField == null && !missing) {
            try {
                bitsField = UnsafeAccess.trustedLookup().findVarHandle(Holder.Reference.class, "ga2$tagBits", long[].class);
                tagsField = UnsafeAccess.trustedLookup().findVarHandle(Holder.Reference.class, "tags", Set.class);
            } catch (ReflectiveOperationException e) {
                missing = true;
            }
        }
        return !missing;
    }
}
