package dev.denismasterherobrine.silicium.jvm;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.ref.SoftReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//? if fabric {
/*import net.fabricmc.loader.impl.launch.FabricLauncherBase;
*///?} elif lambdas {
/*import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;
*///?}

// Minecraft's jar is signed. Whoever opens it with verification keeps a checksum for each of its 30,000 files: 16 MB each time.
public final class JarChecksums {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int WORTH_IT = 1000;
    // A jar something keeps reading is verified again every time.
    private static final int MOST_RESETS = 4;

    private static final Map<JarFile, Integer> RESETS = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile int jarsReset;
    private static volatile long entriesDropped;

    private JarChecksums() {
    }

    public static void init() {
        MemoryReturn.afterLoading(JarChecksums::release);
        MemoryReturn.onIdle(JarChecksums::release);
    }

    private static void release() {
        if (!FeatureManager.isEnabled(Feature.JAR_CHECKSUMS)) {
            return;
        }
        int jars = jarsReset;
        long entries = entriesDropped;
        Jdk jdk;
        try {
            jdk = Jdk.find();
            for (JarFile jar : jdk.openJars()) {
                jdk.reset(jar);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            FeatureManager.disableAtRuntime(Feature.JAR_CHECKSUMS, "this Java keeps the jars it reads in another way: " + e);
            return;
        }
        try {
            for (Manifest manifest : loaderManifests()) {
                prune(manifest);
                jdk.forgetText(manifest);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.debug("[Silicium] The mod loader's manifests stay as they are", e);
        }
        if (jarsReset > jars || entriesDropped > entries) {
            LOGGER.info("[Silicium] Forgot the checksums of signed jars: {} jars start over when they are read again, {} entries of the mod loader's manifests dropped",
                    jarsReset - jars, entriesDropped - entries);
        }
    }

    // What the loaders use a manifest for is in the main attributes and those of packages.
    private static void prune(Manifest manifest) {
        if (manifest == null || manifest.getEntries().size() < WORTH_IT) {
            return;
        }
        int before = manifest.getEntries().size();
        manifest.getEntries().values().removeIf(JarChecksums::onlyChecksums);
        entriesDropped += before - manifest.getEntries().size();
    }

    static boolean onlyChecksums(Attributes attributes) {
        for (Object name : attributes.keySet()) {
            if (!name.toString().toLowerCase(Locale.ROOT).endsWith("-digest")) {
                return false;
            }
        }
        return true;
    }

    //? if fabric {
    /*private static List<Manifest> loaderManifests() throws ReflectiveOperationException {
        List<Manifest> manifests = new ArrayList<>();
        ClassLoader loader = FabricLauncherBase.getLauncher().getTargetClassLoader();
        Object delegate = read(loader, "delegate");
        for (Object metadata : ((Map<?, ?>) read(delegate, "metadataCache")).values()) {
            manifests.add((Manifest) read(metadata, "manifest"));
        }
        return manifests;
    }

    private static Object read(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    *///?} elif lambdas {
    /*private static List<Manifest> loaderManifests() throws ReflectiveOperationException {
        List<Manifest> manifests = new ArrayList<>();
        LoadingModList mods = FMLLoader.getCurrent().getLoadingModList();
        for (IModFileInfo info : mods.getModFiles()) {
            manifests.add(info.getFile().getContents().getManifest());
        }
        for (IModFileInfo info : mods.getPlugins()) {
            manifests.add(info.getFile().getContents().getManifest());
        }
        for (IModFile library : mods.getGameLibraries()) {
            manifests.add(library.getContents().getManifest());
        }
        return manifests;
    }
    *///?} else {
    private static List<Manifest> loaderManifests() throws ReflectiveOperationException {
        return List.of();
    }
    //?}

    // Fields of the JDK, the same from Java 17 to 25. A JarFile without these values is as good as new: it makes them when it needs them.
    private record Jdk(MethodHandles.Lookup lookup, VarHandle manifest, VarHandle verifier, VarHandle verifierReady, Class<?> urlJar, VarHandle urlManifest,
                       VarHandle urlEntries, VarHandle verifierOfManifest, VarHandle manifestText, VarHandle textNeeded) {
        static Jdk find() throws ReflectiveOperationException {
            MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
            Class<?> urlJar = Class.forName("sun.net.www.protocol.jar.URLJarFile");
            Class<?> verifier = Class.forName("java.util.jar.JarVerifier");
            return new Jdk(lookup, lookup.findVarHandle(JarFile.class, "manRef", SoftReference.class),
                    lookup.findVarHandle(JarFile.class, "jv", verifier),
                    lookup.findVarHandle(JarFile.class, "jvInitialized", boolean.class), urlJar,
                    lookup.findVarHandle(urlJar, "superMan", Manifest.class), lookup.findVarHandle(urlJar, "superEntries", Map.class),
                    lookup.findVarHandle(Manifest.class, "jv", verifier), lookup.findVarHandle(verifier, "manifestRawBytes", byte[].class),
                    lookup.findVarHandle(verifier, "parsingMeta", boolean.class));
        }

        // The file of the manifest, 4.5 MB for the game's. Java reads it once, when it looks for signatures.
        void forgetText(Manifest manifest) {
            Object verifier = manifest != null ? this.verifierOfManifest.get(manifest) : null;
            if (verifier != null && !(boolean) this.textNeeded.get(verifier)) {
                this.manifestText.set(verifier, (Object) null);
            }
        }

        void reset(JarFile jar) {
            synchronized (jar) {
                SoftReference<?> reference = (SoftReference<?>) this.manifest.get(jar);
                Object known = reference != null ? reference.get() : null;
                if (known == null && this.urlJar.isInstance(jar)) {
                    known = this.urlManifest.get(jar);
                }
                if (!(known instanceof Manifest parsed) || parsed.getEntries().size() < WORTH_IT || RESETS.merge(jar, 1, Integer::sum) > MOST_RESETS) {
                    return;
                }
                // Never null where the JDK reads a field twice without the lock.
                this.manifest.set(jar, new SoftReference<Manifest>(null));
                this.verifier.set(jar, (Object) null);
                this.verifierReady.set(jar, false);
                if (this.urlJar.isInstance(jar)) {
                    this.urlEntries.set(jar, Map.of());
                    this.urlManifest.set(jar, (Object) null);
                }
                jarsReset++;
            }
        }

        // The jars of the class paths, and those opened for a jar: address.
        Set<JarFile> openJars() throws ReflectiveOperationException {
            Set<JarFile> jars = Collections.newSetFromMap(new IdentityHashMap<>());
            Class<?> factory = Class.forName("sun.net.www.protocol.jar.JarFileFactory");
            Object lock = this.lookup.findStaticVarHandle(factory, "instance", factory).get();
            Map<?, ?> cached = (Map<?, ?>) (Object) this.lookup.findStaticVarHandle(factory, "urlCache", java.util.HashMap.class).get();
            synchronized (lock) {
                cached.keySet().forEach(jar -> jars.add((JarFile) jar));
            }
            Class<?> pathType = Class.forName("jdk.internal.loader.URLClassPath");
            Class<?> jarLoader = Class.forName("jdk.internal.loader.URLClassPath$JarLoader");
            VarHandle loaders = this.lookup.findVarHandle(pathType, "loaders", ArrayList.class);
            VarHandle jarOf = this.lookup.findVarHandle(jarLoader, "jar", JarFile.class);
            for (ClassLoader loader : classLoaders()) {
                Object path = this.classPath(loader, pathType);
                if (path == null) {
                    continue;
                }
                List<?> open;
                synchronized (path) {
                    open = new ArrayList<>((ArrayList<?>) loaders.get(path));
                }
                for (Object each : open) {
                    if (jarLoader.isInstance(each) && jarOf.get(each) instanceof JarFile jar) {
                        jars.add(jar);
                    }
                }
            }
            return jars;
        }

        private Object classPath(ClassLoader loader, Class<?> pathType) throws ReflectiveOperationException {
            Class<?> builtin = Class.forName("jdk.internal.loader.BuiltinClassLoader");
            Class<?> owner = loader instanceof URLClassLoader ? URLClassLoader.class : builtin.isInstance(loader) ? builtin : null;
            return owner != null ? this.lookup.findVarHandle(owner, "ucp", pathType).get(loader) : null;
        }
    }

    // Silicium's own, those above it, and those they keep in a field, as Fabric's does.
    private static Set<ClassLoader> classLoaders() {
        Set<ClassLoader> found = Collections.newSetFromMap(new IdentityHashMap<>());
        List<ClassLoader> open = new ArrayList<>();
        open.add(JarChecksums.class.getClassLoader());
        open.add(ClassLoader.getSystemClassLoader());
        while (!open.isEmpty()) {
            ClassLoader loader = open.remove(open.size() - 1);
            if (loader == null || !found.add(loader)) {
                continue;
            }
            open.add(loader.getParent());
            for (Class<?> type = loader.getClass(); type != null && !type.getName().startsWith("java.") && !type.getName().startsWith("jdk."); type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (ClassLoader.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers()) && field.trySetAccessible()) {
                        try {
                            open.add((ClassLoader) field.get(loader));
                        } catch (IllegalAccessException e) {
                            LOGGER.debug("[Silicium] Could not read {}", field, e);
                        }
                    }
                }
            }
        }
        return found;
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("jarChecksumsReset", jarsReset);
        result.put("jarChecksumEntriesDropped", entriesDropped);
    }
}
