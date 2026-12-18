package dev.denismasterherobrine.silicium.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.resources.model.UnbakedModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModelSelfTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    public static final boolean ENABLED = Boolean.getBoolean("silicium.selftest") || Boolean.getBoolean("silicium.benchmark.selftest");
    private static final int SAMPLE = 2000;

    private ModelSelfTest() {
    }

    static <K> Map<K, String> sample(Map<K, ? extends UnbakedModel> models) {
        List<K> keys = new ArrayList<>(models.keySet());
        Collections.shuffle(keys, new Random(42));
        Map<K, String> out = new HashMap<>();
        for (K key : keys.subList(0, Math.min(SAMPLE, keys.size()))) {
            out.put(key, fingerprint(models.get(key)));
        }
        return out;
    }

    static <K> void verify(String what, Map<K, String> before, Function<K, UnbakedModel> after) {
        int bad = 0;
        long start = System.nanoTime();
        for (Map.Entry<K, String> entry : before.entrySet()) {
            String now = fingerprint(after.apply(entry.getKey()));
            if (!now.equals(entry.getValue())) {
                bad++;
                if (bad <= 5) {
                    LOGGER.warn("[Silicium] Self-test: rebuilt {} {} differs:\n  before: {}\n  after:  {}", what, entry.getKey(), entry.getValue(), now);
                }
            }
        }
        LOGGER.info("[Silicium] Self-test: {} {} rebuilt on demand in {} ms, {} mismatched", before.size(), what,
                (System.nanoTime() - start) / 1_000_000L, bad);
    }

    static String fingerprint(UnbakedModel model) {
        if (model == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(model.getClass().getName());
        if (model instanceof MultiVariant multiVariant) {
            appendVariants(out, multiVariant);
        } else if (model instanceof MultiPart multiPart) {
            for (Selector selector : multiPart.getSelectors()) {
                out.append(" {");
                appendVariants(out, selector.getVariant());
                out.append('}');
            }
        } else if (model instanceof BlockModel blockModel) {
            out.append(" parent=").append(blockModel.getParentLocation())
                    .append(" elements=").append(blockModel.getElements().size())
                    .append(" textures=").append(new TreeSet<>(blockModel.textureMap.keySet()));
        }
        TreeSet<String> dependencies = new TreeSet<>();
        model.getDependencies().forEach(dependency -> dependencies.add(dependency.toString()));
        return out.append(" deps=").append(dependencies).toString();
    }

    private static void appendVariants(StringBuilder out, MultiVariant variants) {
        for (Variant variant : variants.getVariants()) {
            out.append(" [").append(variant.getModelLocation()).append(' ').append(variant.getRotation().getMatrix())
                    .append(" uvlock=").append(variant.isUvLocked()).append(" weight=").append(variant.getWeight()).append(']');
        }
    }
}
