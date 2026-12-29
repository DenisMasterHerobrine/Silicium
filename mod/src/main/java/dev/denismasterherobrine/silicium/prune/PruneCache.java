package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.platform.Platform;
import dev.denismasterherobrine.silicium.core.JarStamp;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class PruneCache {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FILE = "asset-cache.gz";
    private static final String HEADER = "silicium-asset-cache 4";

    record Data(String fingerprint, Set<ResourceLocation> prunedModels, Map<ResourceLocation, Map<ResourceLocation, ImageSize>> prunedTextures,
                Set<ResourceLocation> removedTextures, Map<ResourceLocation, Map<ResourceLocation, String>> keptTextures) {
    }

    private PruneCache() {
    }

    static Data read() {
        Path file = SiliciumConfig.cacheFile(FILE);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            if (!HEADER.equals(reader.readLine())) {
                return null;
            }
            String fingerprint = reader.readLine();
            Set<ResourceLocation> models = new HashSet<>();
            Map<ResourceLocation, Map<ResourceLocation, ImageSize>> textures = new HashMap<>();
            Set<ResourceLocation> removed = new HashSet<>();
            Map<ResourceLocation, Map<ResourceLocation, String>> kept = new HashMap<>();
            Map<ResourceLocation, ImageSize> atlas = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("M ")) {
                    models.add(ResourceLocation.parse(line.substring(2)));
                } else if (line.startsWith("A ")) {
                    atlas = textures.computeIfAbsent(ResourceLocation.parse(line.substring(2)), k -> new HashMap<>());
                } else if (line.startsWith("T ") && atlas != null) {
                    String[] part = line.split(" ");
                    atlas.put(ResourceLocation.parse(part[1]), new ImageSize(Integer.parseInt(part[2]), Integer.parseInt(part[3])));
                } else if (line.startsWith("R ")) {
                    removed.add(ResourceLocation.parse(line.substring(2)));
                } else if (line.startsWith("K ")) {
                    String[] part = line.split(" ", 4);
                    kept.computeIfAbsent(ResourceLocation.parse(part[1]), k -> new HashMap<>()).put(ResourceLocation.parse(part[2]), part[3]);
                }
            }
            return fingerprint != null ? new Data(fingerprint, models, textures, removed, kept) : null;
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[Silicium] Asset pruning: could not read {}", file, e);
            return null;
        }
    }

    static void write(Data data) {
        Path file = SiliciumConfig.cacheFile(FILE);
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(FILE + ".tmp");
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(temp)), StandardCharsets.UTF_8))) {
                writer.write(HEADER);
                writer.write('\n');
                writer.write(data.fingerprint());
                writer.write('\n');
                for (ResourceLocation model : data.prunedModels()) {
                    writer.write("M " + model + "\n");
                }
                for (Map.Entry<ResourceLocation, Map<ResourceLocation, ImageSize>> atlas : data.prunedTextures().entrySet()) {
                    writer.write("A " + atlas.getKey() + "\n");
                    for (Map.Entry<ResourceLocation, ImageSize> texture : atlas.getValue().entrySet()) {
                        writer.write("T " + texture.getKey() + " " + texture.getValue().width() + " " + texture.getValue().height() + "\n");
                    }
                }
                for (ResourceLocation texture : data.removedTextures()) {
                    writer.write("R " + texture + "\n");
                }
                for (Map.Entry<ResourceLocation, Map<ResourceLocation, String>> atlas : data.keptTextures().entrySet()) {
                    for (Map.Entry<ResourceLocation, String> kept : atlas.getValue().entrySet()) {
                        writer.write("K " + atlas.getKey() + " " + kept.getKey() + " " + kept.getValue() + "\n");
                    }
                }
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Silicium] Asset pruning: could not write {}", file, e);
        }
    }

    static String fingerprint(ResourceManager resources, Set<ResourceLocation> hidden) {
        List<String> mods = new ArrayList<>();
        for (LoadedMod mod : Platform.mods()) {
            mods.add(signature(mod.file(), mod.fileName()));
        }
        Collections.sort(mods);
        List<String> packs = new ArrayList<>();
        Path directory = packDirectory();
        resources.listPacks().forEach(pack -> {
            String id = pack.packId();
            packs.add(directory != null && id.startsWith("file/") ? signature(directory.resolve(id.substring("file/".length())), id) : id);
        });
        return "mods=" + hash(mods) + " packs=" + hash(packs) + " blocks=" + hash(ids(BuiltInRegistries.BLOCK)) + " items=" + hash(ids(BuiltInRegistries.ITEM))
                + " fluids=" + hash(ids(BuiltInRegistries.FLUID)) + " hidden=" + hash(hidden.stream().map(ResourceLocation::toString).sorted().toList());
    }

    static String changes(String before, String now) {
        Set<String> old = Set.of(before.split(" "));
        List<String> changed = new ArrayList<>();
        for (String part : now.split(" ")) {
            if (!old.contains(part)) {
                changed.add(part.substring(0, part.indexOf('=')));
            }
        }
        return String.join(", ", changed);
    }

    private static List<String> ids(Registry<?> registry) {
        return registry.keySet().stream().map(ResourceLocation::toString).sorted().toList();
    }

    private static String hash(List<String> values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String value : values) {
                digest.update(value.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest(), 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path packDirectory() {
        try {
            return Minecraft.getInstance().getResourcePackDirectory();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String signature(Path path, String name) {
        try {
            if (Files.isRegularFile(path)) {
                return name + '|' + (path.getFileSystem() == FileSystems.getDefault() ? JarStamp.of(path) : Files.size(path));
            }
        } catch (IOException | RuntimeException e) {
            // Not a file (a folder): its name is all that is known
        }
        return name;
    }
}
