package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.core.CoremodBridge;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AnalysisReport {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private AnalysisReport() {
    }

    public static void write(ModAnalysis analysis, Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, render(analysis), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Silicium] Could not write {}", file, e);
        }
    }

    public static String render(ModAnalysis analysis) {
        StringBuilder out = new StringBuilder();
        out.append("Silicium compatibility analysis - ")
                .append(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append('\n');
        out.append("Mod files: ").append(analysis.files().size())
                .append(", classes: ").append(analysis.totalClasses())
                .append(", mixins: ").append(analysis.totalMixins())
                .append(", time: ").append(analysis.millis()).append(" ms")
                .append(" (").append(analysis.cachedFiles()).append(" files from cache)\n\n");

        out.append("== Optimizations ==\n");
        for (Feature feature : Feature.values()) {
            FeatureManager.Status status = FeatureManager.status(feature);
            out.append(feature.id()).append(": ").append(status.source().text()).append('\n');
            out.append("    ").append(feature.description()).append('\n');
            for (String note : status.notes()) {
                out.append("    - ").append(note).append('\n');
            }
        }

        out.append("\n== Mixins from other mods into classes Silicium modifies ==\n");
        Map<String, List<MixinDecl>> byTarget = analysis.mixinsByTarget();
        boolean any = false;
        for (String watched : CompatProbes.WATCHED_CLASSES.stream().sorted().toList()) {
            List<MixinDecl> mixins = byTarget.getOrDefault(watched, List.of());
            if (mixins.isEmpty()) {
                continue;
            }
            any = true;
            out.append(watched.replace('/', '.')).append('\n');
            for (MixinDecl mixin : mixins) {
                out.append("    ").append(mixin.modId()).append(": ").append(mixin.mixinClass().replace('/', '.')).append('\n');
            }
        }
        if (!any) {
            out.append("(none)\n");
        }

        out.append("\n== Most mixed-into classes ==\n");
        List<Map.Entry<String, List<MixinDecl>>> hotspots = new ArrayList<>(byTarget.entrySet());
        hotspots.sort(Comparator.comparingInt((Map.Entry<String, List<MixinDecl>> e) -> e.getValue().size()).reversed()
                .thenComparing(Map.Entry::getKey));
        for (Map.Entry<String, List<MixinDecl>> entry : hotspots.subList(0, Math.min(25, hotspots.size()))) {
            Set<String> mods = new LinkedHashSet<>();
            entry.getValue().forEach(mixin -> mods.add(mixin.modId()));
            out.append(String.format("%4d mixins from %3d mods  %s%n", entry.getValue().size(), mods.size(),
                    entry.getKey().replace('/', '.')));
        }

        out.append("\n== Mods ==\n");
        List<ModFileReport> files = new ArrayList<>(analysis.files());
        files.sort(Comparator.comparing(ModFileReport::primaryModId));
        for (ModFileReport file : files) {
            out.append(String.format("%-32s %6d classes %5d mixins  %s%s%n", String.join(",", file.modIds()),
                    file.classCount(), file.mixins().size(), file.fileName(),
                    file.error() != null ? "  [scan failed: " + file.error() + "]" : ""));
        }

        out.append("\n== All findings ==\n");
        Map<String, List<ScanHit>> byProbe = new LinkedHashMap<>();
        for (ModFileReport file : analysis.files()) {
            for (ScanHit hit : file.hits()) {
                byProbe.computeIfAbsent(hit.probeId(), k -> new ArrayList<>()).add(hit);
            }
        }
        if (byProbe.isEmpty()) {
            out.append("(none)\n");
        }
        byProbe.forEach((probe, hits) -> {
            out.append(probe).append('\n');
            for (ScanHit hit : hits) {
                out.append("    ").append(hit.kind()).append("  ").append(hit.modId()).append("  ")
                        .append(hit.className().replace('/', '.')).append('\n');
            }
        });
        return out.toString();
    }
}
