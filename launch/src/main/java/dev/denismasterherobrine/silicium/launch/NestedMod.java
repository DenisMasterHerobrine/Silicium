package dev.denismasterherobrine.silicium.launch;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Loaded by Forge and every generation of NeoForge: must not name a class only one of them has.
public final class NestedMod {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String ROOT = "META-INF/silicium/";

    private NestedMod() {
    }

    // The mod jar for this game as a file, or null when this jar has none for it.
    public static Path extract(String minecraft, String loader, Path gameDir) {
        String target = minecraft + "-" + loader;
        try {
            List<String> targets = targets();
            if (!targets.contains(target)) {
                LOGGER.warn("[Silicium] This jar has no version for Minecraft {} on {}; Silicium does nothing. It supports: {}",
                        minecraft, loader, String.join(", ", targets));
                return null;
            }
            byte[] jar;
            try (InputStream in = NestedMod.class.getClassLoader().getResourceAsStream(ROOT + target + ".jar")) {
                if (in == null) {
                    LOGGER.error("[Silicium] The mod jar for {} is missing from Silicium's jar", target);
                    return null;
                }
                jar = in.readAllBytes();
            }
            return store(gameDir.resolve("silicium-cache").resolve("mod"), target, jar);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[Silicium] Could not unpack the mod jar for {}; Silicium does nothing", target, e);
            return null;
        }
    }

    private static Path store(Path dir, String target, byte[] jar) throws IOException {
        String prefix = "silicium-" + target + "-";
        Path file = dir.resolve(prefix + digest(jar).substring(0, 16) + ".jar");
        if (Files.isRegularFile(file) && MessageDigest.isEqual(Files.readAllBytes(file), jar)) {
            return file;
        }
        Files.createDirectories(dir);
        Path temp = Files.createTempFile(dir, prefix, ".tmp");
        try {
            Files.write(temp, jar);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        // Copies of earlier Silicium versions; one a running game still has open stays.
        try (DirectoryStream<Path> old = Files.newDirectoryStream(dir, prefix + "*.jar")) {
            for (Path other : old) {
                if (!other.equals(file)) {
                    try {
                        Files.deleteIfExists(other);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        return file;
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> targets() throws IOException {
        try (InputStream in = NestedMod.class.getClassLoader().getResourceAsStream(ROOT + "targets.txt")) {
            if (in == null) {
                return List.of();
            }
            return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
    }
}
