package dev.denismasterherobrine.silicium.coremod;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

final class ClassIndex {
    static final int PIXELS_GET = 1;
    static final int PIXELS_PUT = 2;
    static final int VERTICES_GET = 4;
    static final int VERTICES_PUT = 8;
    static final int MIXIN = 16;
    static final int LAMBDAS = 32;
    static final int GAME = 64;

    static final String NATIVE_IMAGE = "com/mojang/blaze3d/platform/NativeImage";
    static final String BAKED_QUAD = "net/minecraft/client/renderer/block/model/BakedQuad";

    private static final String CACHE_HEADER = "#silicium-coremod-index 6";
    private static final List<String> SKIPPED_MOD_IDS = List.of("silicium");
    private static final List<String> GAME_MOD_IDS = List.of("minecraft", "neoforge");
    private static final byte[] NATIVE_IMAGE_BYTES = NATIVE_IMAGE.getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] BAKED_QUAD_BYTES = BAKED_QUAD.getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] LAMBDA_BYTES = LambdaRewrite.METAFACTORY_OWNER.getBytes(StandardCharsets.ISO_8859_1);
    private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String NESTED = "#nested";

    record ClassInfo(int flags, int lambdas, Set<String> packages) {
        ClassInfo merge(ClassInfo other) {
            Set<String> all = new HashSet<>(this.packages);
            all.addAll(other.packages);
            return new ClassInfo(this.flags | other.flags, Math.max(this.lambdas, other.lambdas), all);
        }
    }

    record Result(Map<String, ClassInfo> classes, Map<String, String> mods, Set<String> knownPackages, int files,
                  int scannedFiles, long millis) {
        boolean resolvable(ClassInfo info) {
            return this.knownPackages.containsAll(info.packages());
        }

        List<String> unknownPackages(int limit) {
            Map<String, Integer> counts = new HashMap<>();
            this.classes.values().forEach(info -> info.packages().forEach(pkg -> {
                if (!this.knownPackages.contains(pkg)) {
                    counts.merge(pkg, 1, Integer::sum);
                }
            }));
            return counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(limit)
                    .map(e -> e.getKey() + " (" + e.getValue() + ")").toList();
        }
    }

    private record Target(String key, String modId, Path filePath, Path rootPath, boolean lambdasOnly) {
    }

    private record FileResult(String key, String modId, Map<String, ClassInfo> classes) {
    }

    private ClassIndex() {
    }

    static Result build() {
        long start = System.nanoTime();
        List<Target> targets = targets();
        Path cacheFile = FMLPaths.GAMEDIR.get().resolve("silicium-cache").resolve("coremod-index.txt");
        try {
            Files.deleteIfExists(FMLPaths.CONFIGDIR.get().resolve("silicium").resolve("coremod-index.txt"));
        } catch (IOException e) {
            // read-only config folder: the old copy is simply not used
        }
        Map<String, Map<String, ClassInfo>> cache = readCache(cacheFile);

        List<FileResult> results = new ArrayList<>();
        List<Target> toScan = new ArrayList<>();
        for (Target target : targets) {
            Map<String, ClassInfo> cached = target.key() != null ? cache.get(target.key()) : null;
            if (cached != null) {
                results.add(new FileResult(target.key(), target.modId(), cached));
            } else {
                toScan.add(target);
            }
        }
        if (!toScan.isEmpty()) {
            if (toScan.size() <= 32) {
                SiliciumCoreMod.LOGGER.info("[Silicium] Class transformer: reading {}", toScan.stream()
                        .map(t -> t.modId() + " " + (t.key() == null ? t.filePath().toUri() + " root " + (t.rootPath() == null ? null : t.rootPath().toUri()) + " (no key)"
                                : t.key())).toList());
            }
            int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
            AtomicInteger id = new AtomicInteger();
            ExecutorService pool = Executors.newFixedThreadPool(threads, runnable -> {
                Thread thread = new Thread(runnable, "Silicium Class Index #" + id.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });
            try {
                List<Future<FileResult>> futures = new ArrayList<>();
                for (Target target : toScan) {
                    futures.add(pool.submit(() -> scan(target)));
                }
                for (Future<FileResult> future : futures) {
                    try {
                        results.add(future.get());
                    } catch (Exception e) {
                        SiliciumCoreMod.LOGGER.warn("[Silicium] Scanning a mod file for the class transformer failed", e);
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            writeCache(cacheFile, results);
        }

        Map<String, ClassInfo> classes = new HashMap<>();
        Map<String, String> mods = new HashMap<>();
        Set<String> known = knownPackages();
        for (FileResult result : results) {
            ClassInfo nested = result.classes().get(NESTED);
            if (nested != null) {
                known.addAll(nested.packages());
            }
            result.classes().forEach((name, info) -> {
                if (name.equals(NESTED)) {
                    return;
                }
                classes.merge(name, info, ClassInfo::merge);
                mods.putIfAbsent(name, result.modId());
            });
        }
        return new Result(classes, mods, known, targets.size(), toScan.size(), (System.nanoTime() - start) / 1_000_000L);
    }

    private static Set<String> knownPackages() {
        Set<String> packages = new HashSet<>();
        for (ModFileInfo info : LoadingModList.get().getModFiles()) {
            try {
                for (String name : info.getFile().getSecureJar().moduleDataProvider().descriptor().packages()) {
                    packages.add(name.replace('.', '/'));
                }
            } catch (RuntimeException e) {
                // That file's classes count as unknown: classes referring to them are left alone
            }
        }
        ModuleLayer layer = SiliciumCoreMod.class.getModule().getLayer();
        List<ModuleLayer> layers = new ArrayList<>();
        if (layer != null) {
            collectLayers(layer, layers);
        }
        layers.add(ModuleLayer.boot());
        for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
            classPathPackages(entry, packages);
        }
        for (ModuleLayer each : layers) {
            for (Module module : each.modules()) {
                for (String name : module.getPackages()) {
                    packages.add(name.replace('.', '/'));
                }
            }
        }
        return packages;
    }

    private static void classPathPackages(String entry, Set<String> packages) {
        try {
            Path path = Path.of(entry);
            if (Files.isRegularFile(path) && entry.endsWith(".jar")) {
                try (ZipFile zip = new ZipFile(path.toFile())) {
                    Enumeration<? extends ZipEntry> entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        String name = entries.nextElement().getName();
                        int slash = name.lastIndexOf('/');
                        if (name.endsWith(".class") && slash > 0) {
                            packages.add(name.substring(0, slash));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // Unknown: classes referring to it are left alone
        }
    }

    private static void collectLayers(ModuleLayer layer, List<ModuleLayer> out) {
        if (!out.contains(layer)) {
            out.add(layer);
            layer.parents().forEach(parent -> collectLayers(parent, out));
        }
    }

    private static List<Target> targets() {
        List<Target> targets = new ArrayList<>();
        for (ModFileInfo info : LoadingModList.get().getModFiles()) {
            List<String> modIds = info.getMods().stream().map(IModInfo::getModId).toList();
            if (modIds.stream().anyMatch(SKIPPED_MOD_IDS::contains)) {
                continue;
            }
            ModFile file = info.getFile();
            Path filePath = file.getFilePath();
            Path rootPath;
            try {
                rootPath = file.getSecureJar().getRootPath();
            } catch (RuntimeException e) {
                rootPath = null;
            }
            targets.add(new Target(key(filePath), modIds.isEmpty() ? "?" : modIds.getFirst(), filePath, rootPath,
                    modIds.stream().anyMatch(GAME_MOD_IDS::contains)));
        }
        return targets;
    }

    static String key(Path path) {
        try {
            if (!Files.isRegularFile(path)) {
                return null;
            }
            if (path.getFileSystem() == FileSystems.getDefault()) {
                return path.toAbsolutePath() + "|" + JarStamp.of(path);
            }
            Path name = path.getFileName();
            String stamp = JarStamp.nested(path);
            return name == null || stamp == null ? null : "jij:" + name + "|" + stamp;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static FileResult scan(Target target) {
        Map<String, ClassInfo> classes = new HashMap<>();
        try {
            if (target.filePath().getFileSystem() == FileSystems.getDefault() && Files.isRegularFile(target.filePath())) {
                try (ZipFile zip = new ZipFile(target.filePath().toFile())) {
                    Enumeration<? extends ZipEntry> entries = zip.entries();
                    Set<String> nested = new HashSet<>();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (!entry.isDirectory() && isClass(entry.getName())) {
                            try (InputStream in = zip.getInputStream(entry)) {
                                inspect(in.readAllBytes(), classes, target.lambdasOnly());
                            }
                        } else if (entry.getName().startsWith("META-INF/jarjar/") && entry.getName().endsWith(".jar")) {
                            try (InputStream in = zip.getInputStream(entry)) {
                                nestedPackages(in, nested);
                            }
                        }
                    }
                    if (!nested.isEmpty()) {
                        classes.put(NESTED, new ClassInfo(0, 0, nested));
                    }
                }
            } else if (target.rootPath() != null) {
                try (Stream<Path> stream = Files.walk(target.rootPath())) {
                    for (Path path : (Iterable<Path>) stream::iterator) {
                        if (isClass(path.toString().replace('\\', '/')) && Files.isRegularFile(path)) {
                            inspect(Files.readAllBytes(path), classes, target.lambdasOnly());
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            SiliciumCoreMod.LOGGER.warn("[Silicium] Could not scan {} for the class transformer: {}", target.filePath(), e.toString());
            return new FileResult(null, target.modId(), classes);
        }
        return new FileResult(target.key(), target.modId(), classes);
    }

    private static void nestedPackages(InputStream in, Set<String> packages) throws IOException {
        java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(in);
        for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
            String name = entry.getName();
            int slash = name.lastIndexOf('/');
            if (name.endsWith(".class") && slash > 0 && !name.startsWith("META-INF/")) {
                packages.add(name.substring(0, slash));
            } else if (name.startsWith("META-INF/jarjar/") && name.endsWith(".jar")) {
                nestedPackages(new java.io.ByteArrayInputStream(zip.readAllBytes()), packages);
            }
        }
    }

    private static boolean isClass(String name) {
        return name.endsWith(".class") && !name.contains("META-INF/") && !name.endsWith("module-info.class");
    }

    static void inspect(byte[] bytes, Map<String, ClassInfo> out, boolean lambdasOnly) {
        boolean image = !lambdasOnly && contains(bytes, NATIVE_IMAGE_BYTES);
        boolean quad = !lambdasOnly && contains(bytes, BAKED_QUAD_BYTES);
        boolean lambdas = contains(bytes, LAMBDA_BYTES);
        if (!image && !quad && !lambdas) {
            return;
        }
        Collector collector = new Collector();
        new ClassReader(bytes).accept(collector, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        int flags = lambdasOnly ? collector.flags & MIXIN | GAME : collector.flags;
        if (collector.lambdas > 0) {
            flags |= LAMBDAS;
        }
        if ((flags & ~(MIXIN | GAME)) != 0 && collector.name != null) {
            out.merge(collector.name, new ClassInfo(flags, collector.lambdas, collector.packages), ClassInfo::merge);
        }
    }


    private static final class Collector extends ClassVisitor {
        String name;
        int flags;
        int lambdas;
        final Set<String> packages = new HashSet<>();

        Collector() {
            super(Opcodes.ASM9);
        }

        void type(String internalName) {
            if (internalName == null) {
                return;
            }
            int start = 0;
            while (start < internalName.length() && internalName.charAt(start) == '[') {
                start++;
            }
            if (start > 0) {
                if (start >= internalName.length() || internalName.charAt(start) != 'L') {
                    return; // array of a primitive type
                }
                internalName = internalName.substring(start + 1, internalName.length() - 1);
            }
            int slash = internalName.lastIndexOf('/');
            String pkg = slash < 0 ? "" : internalName.substring(0, slash);
            if (!pkg.startsWith("java/") && !pkg.startsWith("javax/") && !pkg.startsWith("jdk/") && !pkg.startsWith("sun/")) {
                this.packages.add(pkg);
            }
        }

        void descriptor(String descriptor) {
            Type type = Type.getType(descriptor);
            if (type.getSort() == Type.METHOD) {
                for (Type argument : type.getArgumentTypes()) {
                    object(argument);
                }
                object(type.getReturnType());
            } else {
                object(type);
            }
        }

        private void object(Type type) {
            if (type.getSort() == Type.ARRAY) {
                type = type.getElementType();
            }
            if (type.getSort() == Type.OBJECT) {
                type(type.getInternalName());
            }
        }

        void constant(Object value) {
            if (value instanceof Type type) {
                if (type.getSort() == Type.METHOD) {
                    descriptor(type.getDescriptor());
                } else {
                    object(type);
                }
            } else if (value instanceof Handle handle) {
                type(handle.getOwner());
                descriptor(handle.getDesc());
            } else if (value instanceof ConstantDynamic dynamic) {
                descriptor(dynamic.getDescriptor());
                constant(dynamic.getBootstrapMethod());
                for (int i = 0; i < dynamic.getBootstrapMethodArgumentCount(); i++) {
                    constant(dynamic.getBootstrapMethodArgument(i));
                }
            }
        }

        @Override
        public void visit(int version, int access, String className, String signature, String superName, String[] interfaces) {
            this.name = className;
            type(superName);
            if (interfaces != null) {
                for (String each : interfaces) {
                    type(each);
                }
            }
        }

        @Override
        public org.objectweb.asm.AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            if (MIXIN_ANNOTATION.equals(descriptor)) {
                this.flags |= MIXIN;
            }
            return null;
        }

        @Override
        public FieldVisitor visitField(int access, String fieldName, String descriptor, String signature, Object value) {
            descriptor(descriptor);
            return null;
        }

        @Override
        public MethodVisitor visitMethod(int access, String methodName, String methodDescriptor, String signature, String[] exceptions) {
            descriptor(methodDescriptor);
            if (exceptions != null) {
                for (String each : exceptions) {
                    type(each);
                }
            }
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitFieldInsn(int opcode, String owner, String field, String fieldDescriptor) {
                    type(owner);
                    descriptor(fieldDescriptor);
                    boolean get = opcode == Opcodes.GETFIELD;
                    if (opcode != Opcodes.GETFIELD && opcode != Opcodes.PUTFIELD) {
                        return;
                    }
                    if (owner.equals(NATIVE_IMAGE) && field.equals("pixels") && fieldDescriptor.equals("J")) {
                        Collector.this.flags |= get ? PIXELS_GET : PIXELS_PUT;
                    } else if (owner.equals(BAKED_QUAD) && field.equals("vertices") && fieldDescriptor.equals("[I")) {
                        Collector.this.flags |= get ? VERTICES_GET : VERTICES_PUT;
                    }
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String method, String descriptor, boolean isInterface) {
                    type(owner);
                    descriptor(descriptor);
                }

                @Override
                public void visitTypeInsn(int opcode, String type) {
                    type(type);
                }

                @Override
                public void visitMultiANewArrayInsn(String descriptor, int dimensions) {
                    descriptor(descriptor);
                }

                @Override
                public void visitLdcInsn(Object value) {
                    constant(value);
                }

                @Override
                public void visitTryCatchBlock(org.objectweb.asm.Label start, org.objectweb.asm.Label end, org.objectweb.asm.Label handler, String type) {
                    type(type);
                }

                @Override
                public void visitInvokeDynamicInsn(String indyName, String descriptor, Handle bootstrap, Object... arguments) {
                    descriptor(descriptor);
                    constant(bootstrap);
                    for (Object argument : arguments) {
                        constant(argument);
                    }
                    if (LambdaRewrite.eligible(indyName, descriptor, bootstrap, arguments)) {
                        Collector.this.lambdas++;
                    }
                }
            };
        }
    }

    static boolean contains(byte[] haystack, byte[] needle) {
        byte first = needle[0];
        int last = haystack.length - needle.length;
        outer:
        for (int i = 0; i <= last; i++) {
            if (haystack[i] != first) {
                continue;
            }
            for (int j = 1; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static Map<String, Map<String, ClassInfo>> readCache(Path file) {
        Map<String, Map<String, ClassInfo>> cache = new HashMap<>();
        try {
            if (!Files.isRegularFile(file)) {
                return cache;
            }
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.getFirst().equals(CACHE_HEADER)) {
                return cache;
            }
            Map<String, ClassInfo> current = null;
            String[] table = new String[0];
            for (String line : lines.subList(1, lines.size())) {
                if (line.startsWith("F ")) {
                    current = new LinkedHashMap<>();
                    table = new String[0];
                    cache.put(line.substring(2), current);
                } else if (line.startsWith("P ")) {
                    table = line.substring(2).isEmpty() ? new String[0] : line.substring(2).split(" ");
                } else if (line.startsWith("C ") && current != null) {
                    String[] parts = line.split(" ", 5);
                    Set<String> packages = new HashSet<>();
                    if (!parts[3].equals("-")) {
                        for (String index : parts[3].split(",")) {
                            packages.add(table[Integer.parseInt(index)]);
                        }
                    }
                    current.put(parts[4], new ClassInfo(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), packages));
                }
            }
        } catch (IOException | RuntimeException e) {
            cache.clear();
        }
        return cache;
    }

    private static void writeCache(Path file, List<FileResult> results) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                writer.write(CACHE_HEADER);
                writer.newLine();
                for (FileResult result : results) {
                    if (result.key() == null) {
                        continue;
                    }
                    writer.write("F " + result.key());
                    writer.newLine();
                    Map<String, Integer> table = new LinkedHashMap<>();
                    result.classes().values().forEach(info -> info.packages().forEach(pkg -> table.putIfAbsent(pkg, table.size())));
                    writer.write("P " + String.join(" ", table.keySet()));
                    writer.newLine();
                    for (Map.Entry<String, ClassInfo> entry : result.classes().entrySet()) {
                        ClassInfo info = entry.getValue();
                        StringBuilder refs = new StringBuilder();
                        for (String pkg : info.packages()) {
                            refs.append(refs.isEmpty() ? "" : ",").append(table.get(pkg));
                        }
                        writer.write("C " + info.flags() + " " + info.lambdas() + " " + (refs.isEmpty() ? "-" : refs) + " " + entry.getKey());
                        writer.newLine();
                    }
                }
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            SiliciumCoreMod.LOGGER.warn("[Silicium] Could not write {}: {}", file, e.toString());
        }
    }
}
