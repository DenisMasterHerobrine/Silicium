package dev.denismasterherobrine.silicium.analysis;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ScanCache {
    private static final String HEADER = "silicium-scan-cache ";

    private ScanCache() {
    }

    static Map<String, ModFileReport> read(Path file) {
        Map<String, ModFileReport> out = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            return out;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String header = reader.readLine();
            if (header == null || !header.equals(HEADER + CompatProbes.VERSION)) {
                return out;
            }
            String key = null;
            String fileName = null;
            List<String> modIds = List.of();
            int classes = 0;
            List<ScanHit> hits = new ArrayList<>();
            List<MixinDecl> mixins = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\t", -1);
                switch (parts[0]) {
                    case "F" -> {
                        if (key != null) {
                            out.put(key, new ModFileReport(key, fileName, modIds, classes, hits, mixins, null));
                        }
                        key = parts[1];
                        fileName = parts[2];
                        modIds = parts[3].isEmpty() ? List.of() : List.of(parts[3].split(","));
                        classes = Integer.parseInt(parts[4]);
                        hits = new ArrayList<>();
                        mixins = new ArrayList<>();
                    }
                    case "H" -> hits.add(new ScanHit(parts[1], parts[2], parts[3], ScanHit.Kind.valueOf(parts[4]), parts[5]));
                    case "X" -> mixins.add(new MixinDecl(parts[1], parts[2],
                            parts[3].isEmpty() ? List.of() : Arrays.asList(parts[3].split(","))));
                    default -> {
                        return new HashMap<>();
                    }
                }
            }
            if (key != null) {
                out.put(key, new ModFileReport(key, fileName, modIds, classes, hits, mixins, null));
            }
        } catch (IOException | RuntimeException e) {
            return new HashMap<>();
        }
        return out;
    }

    static void write(Path file, Collection<ModFileReport> reports) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (BufferedWriter writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            writer.write(HEADER + CompatProbes.VERSION);
            writer.newLine();
            for (ModFileReport report : reports) {
                if (report.key() == null || report.error() != null) {
                    continue;
                }
                writer.write(String.join("\t", "F", report.key(), report.fileName(), String.join(",", report.modIds()),
                        Integer.toString(report.classCount())));
                writer.newLine();
                for (ScanHit hit : report.hits()) {
                    writer.write(String.join("\t", "H", hit.probeId(), hit.modId(), hit.className(), hit.kind().name(), hit.detail()));
                    writer.newLine();
                }
                for (MixinDecl mixin : report.mixins()) {
                    writer.write(String.join("\t", "X", mixin.modId(), mixin.mixinClass(), String.join(",", mixin.targets())));
                    writer.newLine();
                }
            }
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
