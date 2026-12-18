package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

final class AssetTrace {
    private static final int MAX_LINES = 400;

    private final List<Pattern> wanted;
    private final Map<String, String> textures = new ConcurrentHashMap<>();
    private final Map<String, String> models = new ConcurrentHashMap<>();

    private AssetTrace(List<Pattern> wanted) {
        this.wanted = wanted;
    }

    static AssetTrace create() {
        List<Pattern> wanted = new ArrayList<>();
        for (String glob : SiliciumConfig.get().assetExplain()) {
            wanted.add(AssetPruning.globToPattern(glob));
        }
        return wanted.isEmpty() ? null : new AssetTrace(wanted);
    }

    void texture(String texture, String source) {
        if (source != null) {
            this.textures.putIfAbsent(texture, source);
        }
    }

    void model(ResourceLocation file, String source) {
        if (source != null) {
            this.models.putIfAbsent(file.toString(), source);
        }
    }

    List<String> explain() {
        List<String> lines = new ArrayList<>();
        for (String texture : new TreeSet<>(this.textures.keySet())) {
            if (this.wanted.stream().anyMatch(pattern -> pattern.matcher(texture).matches())) {
                if (lines.size() == MAX_LINES) {
                    lines.add("...");
                    break;
                }
                StringBuilder line = new StringBuilder(texture);
                String source = this.textures.get(texture);
                for (int depth = 0; source != null && depth < 32; depth++) {
                    line.append(" <- ").append(source);
                    source = this.models.get(source);
                }
                lines.add(line.toString());
            }
        }
        return lines;
    }
}
