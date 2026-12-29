package dev.denismasterherobrine.silicium.nested;

import com.sun.nio.file.ExtendedOpenOption;
import dev.denismasterherobrine.silicium.analysis.ValueUseCheck;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.RecordComponent;
import java.nio.ByteBuffer;
import java.nio.channels.Channel;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.spi.FileSystemProvider;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import java.util.zip.CRC32C;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class NestedJars {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final boolean SELF_TEST = Boolean.getBoolean("silicium.benchmark") && Boolean.getBoolean("silicium.benchmark.selftest");
    private static final int CHUNK = 1 << 20;
    private static final long DISK_RESERVE = 1L << 30;
    private static final int SAMPLES = 16;
    private static final byte[] EMPTY = new byte[0];

    //? if forge {
    /*private static final String JAR_JAR = "net.minecraftforge.jarjar";
    *///?} else {
    private static final String JAR_JAR = "net.neoforged.jarjar";
    //?}

    private static final Object LOCK = new Object();
    private static Access access;
    private static boolean resolved;
    private static final Map<Key, List<Stored>> STORED = new HashMap<>();
    private static volatile int copies;
    private static volatile long copyBytes;
    private static volatile int files;
    private static volatile long fileBytes;
    private static int sampledFileSystems;
    private static int sampledEntries;
    private static final List<String> MISMATCHES = new ArrayList<>();

    private record Key(int length, int crc) {
    }

    private record Stored(FileChannel file, Path path, int length) {
    }

    private record Candidate(FileSystem fileSystem, SeekableByteChannel channel, byte[] data, int length, int crc) {
    }

    // asksOpen: the old channel must stay open (Forge 1.20.1).
    private record UnionAccess(Class<?> provider, long fileSystems, long embedded, MethodHandle fileSystemOf, boolean asksOpen) {
    }

    private record PathAccess(Class<?> provider, long fileSystems, long innerSystem, MethodHandle valueOf) {
    }

    private record Access(Unsafe unsafe, MethodHandles.Lookup lookup, Class<?> zipFileSystem, long channel, Class<?> byteArrayChannel,
                          long data, long length, long readOnly, UnionAccess union, PathAccess path) {
    }

    private NestedJars() {
    }

    public static void start() {
        Thread thread = new Thread(() -> sweep("start-up"), "Silicium Nested Jars");
        thread.setDaemon(true);
        thread.start();
    }

    public static void sweepLater(String when) {
        FeatureManager.Status status = FeatureManager.peek(Feature.NESTED_JARS);
        if (status != null && status.enabled()) {
            Background.execute(() -> sweep(when));
        }
    }

    private static void sweep(String when) {
        synchronized (LOCK) {
            if (!FeatureManager.isEnabled(Feature.NESTED_JARS)) {
                return;
            }
            if (!resolved) {
                resolved = true;
                access = resolve();
            }
            Access a = access;
            if (a == null) {
                return;
            }
            long start = System.nanoTime();
            int copiesBefore = copies;
            long bytesBefore = copyBytes;
            int filesBefore = files;
            try {
                List<Candidate> candidates = candidates(a);
                if (candidates.isEmpty()) {
                    return;
                }
                Map<Key, List<Candidate>> groups = new LinkedHashMap<>();
                for (Candidate candidate : candidates) {
                    groups.computeIfAbsent(new Key(candidate.length(), candidate.crc()), k -> new ArrayList<>()).add(candidate);
                }
                ByteBuffer io = ByteBuffer.allocateDirect(CHUNK);
                for (Map.Entry<Key, List<Candidate>> group : groups.entrySet()) {
                    List<Candidate> pending = group.getValue();
                    while (!pending.isEmpty()) {
                        Candidate first = pending.get(0);
                        List<Candidate> same = new ArrayList<>();
                        List<Candidate> other = new ArrayList<>();
                        for (Candidate candidate : pending) {
                            (sameContent(candidate, first) ? same : other).add(candidate);
                        }
                        Stored stored = storedFor(a, group.getKey(), first, io);
                        for (Candidate candidate : same) {
                            switchTo(a, candidate, stored);
                        }
                        pending = other;
                    }
                }
            } catch (Throwable t) {
                FeatureManager.disableAtRuntime(Feature.NESTED_JARS, "keeping nested jars on disk failed: " + t);
                LOGGER.warn("[Silicium] Keeping nested jars on disk failed; the remaining ones stay in memory", t);
            } finally {
                if (copies > copiesBefore) {
                    LOGGER.info("[Silicium] Nested jars ({}): {} copies ({}) now read from {} temporary files on disk instead of the heap, {} ms",
                            when, copies - copiesBefore, mb(copyBytes - bytesBefore), files - filesBefore,
                            (System.nanoTime() - start) / 1_000_000);
                }
            }
        }
    }

    private static List<Candidate> candidates(Access a) throws Throwable {
        Set<FileSystem> found = Collections.newSetFromMap(new IdentityHashMap<>());
        for (FileSystemProvider provider : FileSystemProvider.installedProviders()) {
            if (a.union() != null && a.union().provider() == provider.getClass()) {
                for (Object union : values(a.unsafe().getObjectVolatile(provider, a.union().fileSystems()))) {
                    if (a.unsafe().getObjectVolatile(union, a.union().embedded()) instanceof Map<?, ?> embedded) {
                        for (Object metadata : new ArrayList<>(embedded.values())) {
                            if (metadata != null && a.union().fileSystemOf().invoke(metadata) instanceof FileSystem fileSystem) {
                                found.add(fileSystem);
                            }
                        }
                    }
                }
            }
            if (a.path() != null && a.path().provider().isInstance(provider)) {
                for (Object pathFileSystem : values(a.unsafe().getObjectVolatile(provider, a.path().fileSystems()))) {
                    Object lazy = a.unsafe().getObjectVolatile(pathFileSystem, a.path().innerSystem());
                    if (lazy != null && a.path().valueOf().invoke(lazy, (Object) null) instanceof FileSystem fileSystem) {
                        found.add(fileSystem);
                    }
                }
            }
        }
        List<Candidate> candidates = new ArrayList<>();
        for (FileSystem fileSystem : found) {
            if (fileSystem.getClass() != a.zipFileSystem() || !fileSystem.isOpen()) {
                continue;
            }
            Object channel = a.unsafe().getObjectVolatile(fileSystem, a.channel());
            if (channel == null || channel.getClass() != a.byteArrayChannel() || !a.unsafe().getBooleanVolatile(channel, a.readOnly())) {
                continue;
            }
            Object data = a.unsafe().getObjectVolatile(channel, a.data());
            int length = a.unsafe().getIntVolatile(channel, a.length());
            if (!(data instanceof byte[] bytes) || length <= 0 || length > bytes.length) {
                continue;
            }
            CRC32C crc = new CRC32C();
            crc.update(bytes, 0, length);
            candidates.add(new Candidate(fileSystem, (SeekableByteChannel) channel, bytes, length, (int) crc.getValue()));
        }
        return candidates;
    }

    private static List<Object> values(Object map) {
        if (!(map instanceof Map<?, ?> m)) {
            return List.of();
        }
        synchronized (m) {
            return new ArrayList<>(m.values());
        }
    }

    private static boolean sameContent(Candidate a, Candidate b) {
        return a.data() == b.data() || Arrays.equals(a.data(), 0, a.length(), b.data(), 0, b.length());
    }

    private static Stored storedFor(Access a, Key key, Candidate content, ByteBuffer io) throws Throwable {
        List<Stored> stored = STORED.computeIfAbsent(key, k -> new ArrayList<>());
        for (Stored file : stored) {
            if (matches(file.file(), content.data(), content.length(), io)) {
                return file;
            }
        }
        Stored file = write(a, content, io);
        stored.add(file);
        files++;
        fileBytes += content.length();
        return file;
    }

    private static Stored write(Access a, Candidate content, ByteBuffer io) throws Throwable {
        Path dir = directory();
        long free = Files.getFileStore(dir).getUsableSpace();
        if (free < content.length() + DISK_RESERVE) {
            throw new IOException("only " + mb(free) + " free in " + dir);
        }
        Path path = null;
        FileChannel file = null;
        for (int attempt = 0; file == null; attempt++) {
            path = dir.resolve("silicium-nested-" + Long.toUnsignedString(ThreadLocalRandom.current().nextLong(), 36) + ".tmp");
            try {
                file = FileChannel.open(path, openOptions(), fileAttributes(dir));
            } catch (FileAlreadyExistsException e) {
                if (attempt >= 4) {
                    throw e;
                }
            }
        }
        try {
            // An interrupted reader must not close the channel for everyone.
            if (!file.getClass().getName().equals("sun.nio.ch.FileChannelImpl")) {
                throw new IOException("unexpected file channel " + file.getClass().getName());
            }
            a.lookup().findVirtual(file.getClass(), "setUninterruptible", MethodType.methodType(void.class)).invoke(file);
            long at = 0;
            while (at < content.length()) {
                int n = (int) Math.min(CHUNK, content.length() - at);
                io.clear();
                io.put(content.data(), (int) at, n);
                io.flip();
                while (io.hasRemaining()) {
                    at += file.write(io, at);
                }
            }
            if (!matches(file, content.data(), content.length(), io)) {
                throw new IOException("the copy in " + path + " differs from the original");
            }
            return new Stored(file, path, content.length());
        } catch (Throwable t) {
            file.close();
            throw t;
        }
    }

    private static boolean matches(FileChannel file, byte[] data, int length, ByteBuffer io) throws IOException {
        if (file.size() != length) {
            return false;
        }
        long at = 0;
        while (at < length) {
            int n = (int) Math.min(CHUNK, length - at);
            io.clear().limit(n);
            while (io.hasRemaining()) {
                if (file.read(io, at + io.position()) < 0) {
                    return false;
                }
            }
            io.flip();
            if (io.mismatch(ByteBuffer.wrap(data, (int) at, n)) >= 0) {
                return false;
            }
            at += n;
        }
        return true;
    }

    private static Path directory() throws IOException {
        Path dir = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath();
        String type = Files.getFileStore(dir).type();
        if (type.equalsIgnoreCase("tmpfs") || type.equalsIgnoreCase("ramfs")) {
            dir = Platform.gameDir().resolve(".silicium");
            Files.createDirectories(dir);
        }
        return dir;
    }

    private static Set<OpenOption> openOptions() {
        Set<OpenOption> options = new HashSet<>(List.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.READ,
                StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE));
        if (File.separatorChar == '\\') {
            options.add(ExtendedOpenOption.NOSHARE_WRITE);
            options.add(ExtendedOpenOption.NOSHARE_DELETE);
        }
        return options;
    }

    private static FileAttribute<?>[] fileAttributes(Path dir) {
        if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            return new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))};
        }
        return new FileAttribute<?>[0];
    }

    private static void switchTo(Access a, Candidate candidate, Stored stored) throws IOException {
        Map<Path, Long> before = SELF_TEST ? sample(candidate.fileSystem(), null) : null;
        FileChannel view = new SharedFileChannel(stored.file(), stored.length());
        if (!a.unsafe().compareAndSwapObject(candidate.fileSystem(), a.channel(), candidate.channel(), view)) {
            return;
        }
        // Readers hold the old channel's lock: once it is free, nothing uses the channel any more.
        synchronized (candidate.channel()) {
            if (a.union() != null && a.union().asksOpen()) {
                a.unsafe().putIntVolatile(candidate.channel(), a.length(), 0);
                a.unsafe().putObjectVolatile(candidate.channel(), a.data(), EMPTY);
            } else {
                candidate.channel().close();
            }
        }
        copies++;
        copyBytes += candidate.length();
        if (before != null) {
            sample(candidate.fileSystem(), before);
        }
    }

    private static Map<Path, Long> sample(FileSystem fileSystem, Map<Path, Long> earlier) {
        Map<Path, Long> sums = new LinkedHashMap<>();
        try {
            List<Path> entries;
            if (earlier == null) {
                try (Stream<Path> walk = Files.walk(fileSystem.getRootDirectories().iterator().next())) {
                    entries = walk.filter(Files::isRegularFile).limit(4096).toList();
                }
                int step = Math.max(1, entries.size() / SAMPLES);
                List<Path> picked = new ArrayList<>();
                for (int i = 0; i < entries.size() && picked.size() < SAMPLES; i += step) {
                    picked.add(entries.get(i));
                }
                entries = picked;
            } else {
                entries = new ArrayList<>(earlier.keySet());
            }
            for (Path entry : entries) {
                CRC32C crc = new CRC32C();
                crc.update(Files.readAllBytes(entry));
                sums.put(entry, crc.getValue());
            }
        } catch (IOException | RuntimeException e) {
            MISMATCHES.add(fileSystem + ": " + e);
            return null;
        }
        if (earlier != null) {
            sampledFileSystems++;
            sampledEntries += earlier.size();
            if (!sums.equals(earlier)) {
                MISMATCHES.add(fileSystem + ": entries read differently after the switch");
            }
        }
        return sums;
    }

    private static Access resolve() {
        try {
            Module zipModule = ModuleLayer.boot().findModule("jdk.zipfs").orElse(null);
            Class<?> zip = zipModule != null ? Class.forName(zipModule, "jdk.nio.zipfs.ZipFileSystem") : null;
            Class<?> byteArrayChannel = zipModule != null ? Class.forName(zipModule, "jdk.nio.zipfs.ByteArrayChannel") : null;
            if (zip == null || byteArrayChannel == null) {
                return unavailable("the JDK's zip file system classes were not found");
            }
            String escape = channelEscapes(zip);
            if (escape != null) {
                return unavailable("the JDK's zip file system hands its channel to other code (" + escape + ")");
            }
            UnionAccess union = null;
            PathAccess path = null;
            List<String> notes = new ArrayList<>();
            for (FileSystemProvider provider : FileSystemProvider.installedProviders()) {
                if (union == null && provider.getClass().getName().equals("cpw.mods.niofs.union.UnionFileSystemProvider")) {
                    union = unionAccess(provider.getClass(), notes);
                }
                Class<?> pathProvider = superclassNamed(provider.getClass(), JAR_JAR + ".nio.pathfs.PathFileSystemProvider");
                if (path == null && pathProvider != null) {
                    path = pathAccess(pathProvider, notes);
                }
            }
            if (union == null && path == null) {
                return unavailable("the mod loader's jar file systems were not recognized" + (notes.isEmpty() ? "" : ": " + String.join("; ", notes)));
            }
            for (String note : notes) {
                LOGGER.info("[Silicium] Nested jars: {}", note);
            }
            return new Access(UnsafeAccess.unsafe(), UnsafeAccess.trustedLookup(), zip,
                    UnsafeAccess.fieldOffset(zip, "ch", SeekableByteChannel.class), byteArrayChannel,
                    UnsafeAccess.fieldOffset(byteArrayChannel, "buf", byte[].class),
                    UnsafeAccess.fieldOffset(byteArrayChannel, "last", int.class),
                    UnsafeAccess.fieldOffset(byteArrayChannel, "readonly", boolean.class), union, path);
        } catch (Throwable t) {
            return unavailable("the JDK or mod loader internals differ (" + t + ")");
        }
    }

    private static Access unavailable(String reason) {
        FeatureManager.disableAtRuntime(Feature.NESTED_JARS, reason);
        return null;
    }

    private static UnionAccess unionAccess(Class<?> provider, List<String> notes) {
        try {
            ClassLoader loader = provider.getClassLoader();
            Class<?> unionFileSystem = Class.forName("cpw.mods.niofs.union.UnionFileSystem", false, loader);
            Class<?> metadata = Class.forName("cpw.mods.niofs.union.UnionFileSystem$EmbeddedFileSystemMetadata", false, loader);
            if (!metadata.isRecord()) {
                notes.add("union file systems skipped: their metadata is not a record");
                return null;
            }
            String fileSystemComponent = null;
            Set<String> channelComponents = new HashSet<>();
            for (RecordComponent component : metadata.getRecordComponents()) {
                if (component.getType() == FileSystem.class) {
                    fileSystemComponent = component.getName();
                } else if (Channel.class.isAssignableFrom(component.getType())) {
                    channelComponents.add(component.getName());
                }
            }
            if (fileSystemComponent == null) {
                notes.add("union file systems skipped: no file system in their metadata");
                return null;
            }
            boolean[] asksOpen = new boolean[1];
            String read = componentReads(unionFileSystem, metadata, channelComponents, asksOpen);
            if (read != null) {
                notes.add("union file systems skipped: " + read);
                return null;
            }
            MethodHandle fileSystemOf = UnsafeAccess.trustedLookup().findGetter(metadata, fileSystemComponent, FileSystem.class);
            return new UnionAccess(provider, UnsafeAccess.fieldOffset(provider, "fileSystems", Map.class),
                    UnsafeAccess.fieldOffset(unionFileSystem, "embeddedFileSystems", Map.class), fileSystemOf, asksOpen[0]);
        } catch (Throwable t) {
            notes.add("union file systems skipped: " + t);
            return null;
        }
    }

    private static PathAccess pathAccess(Class<?> provider, List<String> notes) {
        try {
            ClassLoader loader = provider.getClassLoader();
            Class<?> pathFileSystem = Class.forName(JAR_JAR + ".nio.pathfs.PathFileSystem", false, loader);
            Class<?> lazy = Class.forName(JAR_JAR + ".nio.util.Lazy", false, loader);
            MethodHandle valueOf = UnsafeAccess.trustedLookup().findVirtual(lazy, "orElse", MethodType.methodType(Object.class, Object.class));
            return new PathAccess(provider, UnsafeAccess.fieldOffset(provider, "fileSystems", Map.class),
                    UnsafeAccess.fieldOffset(pathFileSystem, "innerSystem", lazy), valueOf);
        } catch (Throwable t) {
            notes.add("path file systems skipped: " + t);
            return null;
        }
    }

    private static Class<?> superclassNamed(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    private static String channelEscapes(Class<?> zip) {
        String owner = Type.getInternalName(zip);
        ValueUseCheck.Policy policy = new ValueUseCheck.Policy() {
            @Override
            public boolean isSource(AbstractInsnNode insn) {
                return insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(owner) && field.name.equals("ch");
            }

            @Override
            public boolean allowedReceiver(MethodInsnNode call) {
                return true;
            }
        };
        for (Class<?> member : zip.getNestMembers()) {
            ClassNode node = classNode(member);
            if (node == null) {
                return "the class file of " + member.getName() + " could not be read";
            }
            String problem = ValueUseCheck.check(node, node.methods, policy);
            if (problem != null) {
                return problem;
            }
        }
        return null;
    }

    private static String componentReads(Class<?> host, Class<?> record, Set<String> components, boolean[] asksOpen) {
        if (components.isEmpty()) {
            return null;
        }
        String owner = Type.getInternalName(record);
        for (Class<?> member : host.getNestMembers()) {
            if (member == record) {
                continue;
            }
            ClassNode node = classNode(member);
            if (node == null) {
                return "the class file of " + member.getName() + " could not be read";
            }
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    boolean reads = insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                            && field.owner.equals(owner) && components.contains(field.name)
                            || insn instanceof MethodInsnNode call && call.owner.equals(owner) && components.contains(call.name)
                            || insn instanceof InvokeDynamicInsnNode indy && Arrays.stream(indy.bsmArgs).anyMatch(arg ->
                            arg instanceof Handle handle && handle.getOwner().equals(owner) && components.contains(handle.getName()));
                    if (reads && insn.getOpcode() == Opcodes.GETFIELD && onlyAsksOpen(insn)) {
                        asksOpen[0] = true;
                    } else if (reads) {
                        return node.name + "." + method.name + " reads the channel it keeps";
                    }
                }
            }
        }
        return null;
    }

    private static boolean onlyAsksOpen(AbstractInsnNode read) {
        AbstractInsnNode next = read.getNext();
        while (next != null && next.getOpcode() < 0) {
            next = next.getNext();
        }
        return next instanceof MethodInsnNode call && call.name.equals("isOpen") && call.desc.equals("()Z");
    }

    private static ClassNode classNode(Class<?> type) {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getModule().isNamed() ? type.getModule().getResourceAsStream(resource)
                : type.getClassLoader() != null ? type.getClassLoader().getResourceAsStream(resource) : null) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, 0);
            return node;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String mb(long bytes) {
        return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    public static List<String> statusLines() {
        if (copies == 0) {
            return List.of();
        }
        return List.of(String.format(Locale.ROOT, "Nested jars: %d copies (%s) read from %d temporary files (%s) instead of the heap",
                copies, mb(copyBytes), files, mb(fileBytes)));
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("nestedJarCopies", copies);
        result.put("nestedJarCopyBytes", copyBytes);
        result.put("nestedJarFiles", files);
        result.put("nestedJarFileBytes", fileBytes);
    }

    public static List<String> selfTest() {
        synchronized (LOCK) {
            List<String> lines = new ArrayList<>();
            lines.add(String.format(Locale.ROOT, "nested jars: %d copies switched to %d files, %d of them sampled (%d entries), %d mismatched",
                    copies, files, sampledFileSystems, sampledEntries, MISMATCHES.size()));
            MISMATCHES.stream().limit(10).forEach(problem -> lines.add("nested jar mismatch: " + problem));
            return lines;
        }
    }
}
