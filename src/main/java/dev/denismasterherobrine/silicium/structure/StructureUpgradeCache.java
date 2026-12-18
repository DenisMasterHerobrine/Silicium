package dev.denismasterherobrine.silicium.structure;

import dev.denismasterherobrine.silicium.analysis.CompatibilityAnalyzer;
import dev.denismasterherobrine.silicium.analysis.ModAnalysis;
import dev.denismasterherobrine.silicium.analysis.ModFileReport;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StructureUpgradeCache {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FORMAT = "1";
    private static final long MAX_BYTES = 256L << 20;
    private static final long PRUNE_TO_BYTES = 192L << 20;

    private static final AtomicLong HITS = new AtomicLong();
    private static final AtomicLong STORED = new AtomicLong();
    private static final AtomicLong FAILURES = new AtomicLong();
    private static volatile Path directory;
    private static volatile boolean unavailable;

    private StructureUpgradeCache() {
    }

    public static CompoundTag upgrade(CompoundTag tag, int version, Supplier<CompoundTag> original) {
        if (version >= SharedConstants.getCurrentVersion().getDataVersion().getVersion() || !FeatureManager.isEnabled(Feature.STRUCTURE_CACHE)) {
            return original.get();
        }
        Path dir = directory();
        String name = dir != null ? name(tag, version) : null;
        if (name == null) {
            return original.get();
        }
        Path file = dir.resolve(name.substring(0, 2)).resolve(name + ".nbt");
        if (Files.isRegularFile(file)) {
            try {
                CompoundTag cached = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                HITS.incrementAndGet();
                touch(file);
                return cached;
            } catch (IOException | RuntimeException e) {
                LOGGER.debug("[Silicium] Stored structure {} could not be read; upgrading it again", file, e);
                deleteQuietly(file);
            }
        }
        CompoundTag result = original.get();
        CompoundTag copy = result.copy();
        Background.execute(() -> store(file, copy));
        return result;
    }

    private static void store(Path file, CompoundTag tag) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "upgrade", ".tmp");
            try {
                NbtIo.writeCompressed(tag, temp);
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                STORED.incrementAndGet();
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | RuntimeException e) {
            if (FAILURES.incrementAndGet() == 1) {
                LOGGER.warn("[Silicium] Could not store an upgraded structure file in {}", file.getParent(), e);
            }
        }
    }

    private static String name(CompoundTag tag, int version) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DataOutputStream out = new DataOutputStream(new DigestStream(digest))) {
                NbtIo.write(tag, out);
            }
            return HexFormat.of().formatHex(digest.digest()) + "-" + version;
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            return null;
        }
    }

    private static Path directory() {
        Path dir = directory;
        if (dir != null || unavailable) {
            return dir;
        }
        synchronized (StructureUpgradeCache.class) {
            if (directory != null || unavailable) {
                return directory;
            }
            ModAnalysis analysis = SiliciumBootstrap.analysis();
            if (analysis == null) {
                return null;
            }
            try {
                Path root = FMLPaths.GAMEDIR.get().resolve("silicium-cache").resolve("structures");
                dir = root.resolve(generation(analysis));
                Files.createDirectories(dir);
                Path current = dir;
                Background.execute(() -> housekeeping(root, current));
                directory = dir;
            } catch (IOException | RuntimeException | NoSuchAlgorithmException e) {
                unavailable = true;
                LOGGER.warn("[Silicium] The structure upgrade cache is not available", e);
            }
            return directory;
        }
    }

    private static String generation(ModAnalysis analysis) throws NoSuchAlgorithmException {
        List<String> parts = new ArrayList<>();
        parts.add(FORMAT);
        parts.add(SharedConstants.getCurrentVersion().getId());
        parts.add(Integer.toString(SharedConstants.getCurrentVersion().getDataVersion().getVersion()));
        List<String> mods = CompatibilityAnalyzer.dataFixingMods(analysis);
        for (ModFileReport file : analysis.files()) {
            if (file.modIds().stream().anyMatch(mods::contains)) {
                parts.add(file.fileName() + "|" + file.key());
            }
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(String.join("\n", parts).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash, 0, 8);
    }

    private static void housekeeping(Path root, Path current) {
        try (Stream<Path> generations = Files.list(root)) {
            for (Path old : generations.filter(path -> !path.equals(current) && Files.isDirectory(path)).toList()) {
                deleteTree(old);
            }
        } catch (IOException e) {
            LOGGER.debug("[Silicium] Could not list {}", root, e);
        }
        record Entry(Path path, long size, long modified) {
        }
        List<Entry> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(current)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                files.add(new Entry(path, Files.size(path), Files.getLastModifiedTime(path).toMillis()));
            }
        } catch (IOException | RuntimeException e) {
            return;
        }
        long total = files.stream().mapToLong(Entry::size).sum();
        if (total <= MAX_BYTES) {
            return;
        }
        files.sort(Comparator.comparingLong(Entry::modified));
        for (Entry entry : files) {
            if (total <= PRUNE_TO_BYTES) {
                break;
            }
            deleteQuietly(entry.path());
            total -= entry.size();
        }
    }

    private static void touch(Path file) {
        try {
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // Only used to prune the least recently used files
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                deleteQuietly(path);
            }
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Read again or pruned next time
        }
    }

    public static List<String> selfTest(net.minecraft.server.MinecraftServer server) {
        Path dir = directory;
        if (dir == null) {
            return List.of("structure cache: not used");
        }
        int current = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        int compared = 0;
        int differ = 0;
        int notStored = 0;
        net.minecraft.resources.FileToIdConverter lister = new net.minecraft.resources.FileToIdConverter("structure", ".nbt");
        for (Map.Entry<net.minecraft.resources.ResourceLocation, net.minecraft.server.packs.resources.Resource> entry
                : lister.listMatchingResources(server.getResourceManager()).entrySet()) {
            if (compared >= 200) {
                break;
            }
            try (java.io.InputStream in = entry.getValue().open()) {
                CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                int version = net.minecraft.nbt.NbtUtils.getDataVersion(tag, 500);
                String name = version < current ? name(tag, version) : null;
                if (name == null) {
                    continue;
                }
                Path file = dir.resolve(name.substring(0, 2)).resolve(name + ".nbt");
                if (!Files.isRegularFile(file)) {
                    notStored++;
                    continue;
                }
                CompoundTag stored = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                CompoundTag fresh = net.minecraft.util.datafix.DataFixTypes.STRUCTURE.updateToCurrentVersion(
                        net.minecraft.util.datafix.DataFixers.getDataFixer(), tag, version);
                compared++;
                if (!stored.equals(fresh) && ++differ <= 3) {
                    LOGGER.warn("[Silicium] Self-test: stored upgrade of structure {} differs from a fresh upgrade", entry.getKey());
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("[Silicium] Self-test: structure {} could not be checked", entry.getKey(), e);
            }
        }
        return List.of(String.format(Locale.ROOT, "structure cache: %d stored upgrades compared with a fresh upgrade, %d differ "
                + "(%d older structure files not stored, i.e. not loaded yet)", compared, differ, notStored));
    }

    public static List<String> statusLines() {
        if (HITS.get() + STORED.get() == 0) {
            return List.of();
        }
        return List.of(String.format(Locale.ROOT, "Structure files: %d upgraded copies read from disk, %d upgraded and stored", HITS.get(), STORED.get()));
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("structuresFromCache", HITS.get());
        result.put("structuresStored", STORED.get());
    }

    private static final class DigestStream extends OutputStream {
        private final MessageDigest digest;

        DigestStream(MessageDigest digest) {
            this.digest = digest;
        }

        @Override
        public void write(int b) {
            this.digest.update((byte) b);
        }

        @Override
        public void write(byte[] b, int off, int len) {
            this.digest.update(b, off, len);
        }
    }
}
