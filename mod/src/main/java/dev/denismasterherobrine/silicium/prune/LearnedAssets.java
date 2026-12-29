package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.Background;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class LearnedAssets {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FILE = "asset-learned.txt";
    private static final String HEADER = "# silicium learned assets 2";
    private static final int MAX_UNUSED = 5;
    private static volatile LearnedAssets instance;

    private final Path file;
    private final Map<String, Integer> textures = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, Integer> models = new ConcurrentHashMap<>();
    private final AtomicBoolean savePending = new AtomicBoolean();
    private volatile String loaded;

    private LearnedAssets(Path file) {
        this.file = file;
    }

    static LearnedAssets get() {
        LearnedAssets learned = instance;
        if (learned == null) {
            synchronized (LearnedAssets.class) {
                learned = instance;
                if (learned == null) {
                    instance = learned = load(SiliciumConfig.cacheFile(FILE));
                }
            }
        }
        return learned;
    }

    private static LearnedAssets load(Path file) {
        LearnedAssets learned = new LearnedAssets(file);
        if (!Files.isRegularFile(file)) {
            return learned;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.get(0).equals(HEADER)) {
                return learned;
            }
            int forgotten = 0;
            for (String line : lines) {
                String[] parts = line.split(" ", 3);
                if (parts.length < 3 || line.startsWith("#")) {
                    continue;
                }
                if (parts[0].equals("loaded")) {
                    learned.loaded = parts[2];
                    continue;
                }
                int unused = Integer.parseInt(parts[1]) + 1;
                if (unused > MAX_UNUSED) {
                    forgotten++;
                } else if (parts[0].equals("texture")) {
                    learned.textures.put(parts[2], unused);
                } else if (parts[0].equals("model") && ResourceLocation.tryParse(parts[2]) != null) {
                    learned.models.put(ResourceLocation.parse(parts[2]), unused);
                }
            }
            if (forgotten > 0) {
                LOGGER.info("[Silicium] Asset pruning: forgot {} assets nothing asked for in the last {} starts", forgotten, MAX_UNUSED);
            }
            learned.saveLater();
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Silicium] Asset pruning: could not read {}", file, e);
        }
        return learned;
    }

    boolean loaded(String fingerprint) {
        return fingerprint != null && fingerprint.equals(this.loaded);
    }

    void setLoaded(String fingerprint) {
        if (fingerprint != null && !fingerprint.equals(this.loaded)) {
            this.loaded = fingerprint;
            this.saveLater();
        }
    }

    boolean hasTexture(ResourceLocation atlas, ResourceLocation texture) {
        return !this.textures.isEmpty() && this.textures.containsKey(atlas + " " + texture);
    }

    Set<ResourceLocation> models() {
        return this.models.keySet();
    }

    int textureCount() {
        return this.textures.size();
    }

    Set<ResourceLocation> textures(ResourceLocation atlas) {
        Set<ResourceLocation> out = new HashSet<>();
        String prefix = atlas + " ";
        for (String entry : this.textures.keySet()) {
            ResourceLocation texture = entry.startsWith(prefix) ? ResourceLocation.tryParse(entry.substring(prefix.length())) : null;
            if (texture != null) {
                out.add(texture);
            }
        }
        return out;
    }

    void texture(ResourceLocation atlas, ResourceLocation texture) {
        Integer before = this.textures.put(atlas + " " + texture, 0);
        if (before == null || before != 0) {
            this.saveLater();
        }
    }

    void model(ResourceLocation file) {
        Integer before = this.models.put(file, 0);
        if (before == null || before != 0) {
            this.saveLater();
        }
    }

    private void saveLater() {
        if (this.savePending.compareAndSet(false, true)) {
            Background.schedule(this::save, 5, TimeUnit.SECONDS);
        }
    }

    private void save() {
        this.savePending.set(false);
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        lines.add("# Assets Silicium's asset pruning found in use only when they were needed. They are loaded up front from now on,");
        lines.add("# until nothing asks for them in " + MAX_UNUSED + " starts in a row (the number counts those starts).");
        lines.add("# Deleting this file is harmless: they are found again the same way.");
        String loadedPack = this.loaded;
        if (loadedPack != null) {
            lines.add("loaded 0 " + loadedPack);
        }
        new TreeMap<>(this.textures).forEach((texture, unused) -> lines.add("texture " + unused + " " + texture));
        Map<String, Integer> sortedModels = new TreeMap<>();
        this.models.forEach((model, unused) -> sortedModels.put(model.toString(), unused));
        sortedModels.forEach((model, unused) -> lines.add("model " + unused + " " + model));
        try {
            Files.createDirectories(this.file.getParent());
            Path temp = this.file.resolveSibling(FILE + ".tmp");
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Silicium] Asset pruning: could not write {}", this.file, e);
        }
    }
}
