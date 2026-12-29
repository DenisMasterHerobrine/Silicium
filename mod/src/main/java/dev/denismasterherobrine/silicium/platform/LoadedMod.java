package dev.denismasterherobrine.silicium.platform;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

// Must not reference game classes.
public abstract class LoadedMod {
    @FunctionalInterface
    public interface Content {
        byte[] read() throws IOException;
    }

    @FunctionalInterface
    public interface Visitor {
        void file(String name, Content content) throws IOException;
    }

    private final List<String> ids;
    private final Set<String> required;
    private final String fileName;
    private final Path file;
    private volatile Set<String> packages;

    protected LoadedMod(List<String> ids, Set<String> required, String fileName, Path file) {
        this.ids = ids;
        this.required = required;
        this.fileName = fileName;
        this.file = file;
    }

    public List<String> ids() {
        return this.ids;
    }

    public Set<String> required() {
        return this.required;
    }

    public String fileName() {
        return this.fileName;
    }

    public Path file() {
        return this.file;
    }

    public boolean plainJar() {
        return this.file != null && this.file.getFileSystem() == FileSystems.getDefault() && Files.isRegularFile(this.file);
    }

    public void visit(Visitor visitor) throws IOException {
        if (this.plainJar()) {
            visitZip(this.file, visitor);
        } else {
            this.visitContents(visitor);
        }
    }

    public Set<String> packages() {
        Set<String> known = this.packages;
        if (known == null) {
            Set<String> found = new HashSet<>();
            try {
                this.visit((name, content) -> {
                    int slash = name.lastIndexOf('/');
                    if (slash > 0 && name.endsWith(".class") && !name.startsWith("META-INF/")) {
                        found.add(name.substring(0, slash).replace('/', '.'));
                    }
                });
            } catch (IOException | RuntimeException e) {
                return Set.copyOf(found);
            }
            this.packages = known = Set.copyOf(found);
        }
        return known;
    }

    protected abstract void visitContents(Visitor visitor) throws IOException;

    protected static void visitTree(Path root, Visitor visitor) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : (Iterable<Path>) paths::iterator) {
                if (Files.isRegularFile(path)) {
                    visitor.file(root.relativize(path).toString().replace('\\', '/'), () -> Files.readAllBytes(path));
                }
            }
        }
    }

    private static void visitZip(Path jar, Visitor visitor) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory()) {
                    visitor.file(entry.getName(), () -> {
                        try (InputStream in = zip.getInputStream(entry)) {
                            return in.readAllBytes();
                        }
                    });
                }
            }
        }
    }
}
