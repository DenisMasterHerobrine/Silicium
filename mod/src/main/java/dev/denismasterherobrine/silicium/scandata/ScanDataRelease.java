package dev.denismasterherobrine.silicium.scandata;

//? if !fabric {
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.ModFileScanData;
import dev.denismasterherobrine.silicium.report.CallerSampler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class ScanDataRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final AtomicInteger RESCANS = new AtomicInteger();
    private static final AtomicInteger RE_RELEASES = new AtomicInteger();
    private static final int LOGGED_RESCANS = 5;
    private static final long UNUSED_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final long IDLE_UNUSED_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final List<Rescan> RELEASED = new CopyOnWriteArrayList<>();
    private static volatile boolean done;
    private static volatile String summary;

    private ScanDataRelease() {
    }

    public static synchronized void releaseOnce() {
        if (done) {
            return;
        }
        done = true;
        if (!FeatureManager.isEnabled(Feature.SCAN_DATA_RELEASE)) {
            return;
        }
        try {
            readAhead();
            release();
            Background.scheduleRepeating(ScanDataRelease::releaseUnused, 30, TimeUnit.SECONDS);
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.SCAN_DATA_RELEASE, "releasing the mod scan data failed: " + t);
        }
    }

    // NeoForge reads the data once more when the first player joins, on the network thread.
    private static void readAhead() {
        //? if neoforge {
        try {
            Class.forName("net.neoforged.neoforge.network.configuration.CheckExtensibleEnums", true, ScanDataRelease.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            LOGGER.debug("[Silicium] NeoForge's networked enums are looked for when a player joins", e);
        }
        //?}
    }

    private static void release() throws ReflectiveOperationException {
        Unsafe unsafe = UnsafeAccess.unsafe();
        long classesOffset = unsafe.objectFieldOffset(ModFileScanData.class.getDeclaredField("classes"));
        long annotationsOffset = unsafe.objectFieldOffset(ModFileScanData.class.getDeclaredField("annotations"));
        int files = 0;
        long classes = 0;
        long annotations = 0;
        for (ModFileScanData data : ModList.get().getAllScanData()) {
            ModFile file = modFile(data);
            Object currentClasses = unsafe.getObjectVolatile(data, classesOffset);
            Object currentAnnotations = unsafe.getObjectVolatile(data, annotationsOffset);
            if (file == null || currentClasses instanceof LazyScanSet || !(currentClasses instanceof Set<?> classSet)
                    || !(currentAnnotations instanceof Set<?> annotationSet)) {
                continue;
            }
            Rescan rescan = new Rescan(file);
            classes += classSet.size();
            annotations += annotationSet.size();
            rescan.classSet = new LazyScanSet<>(rescan::classes);
            rescan.annotationSet = new LazyScanSet<>(rescan::annotations);
            unsafe.putObjectVolatile(data, classesOffset, rescan.classSet);
            unsafe.putObjectVolatile(data, annotationsOffset, rescan.annotationSet);
            RELEASED.add(rescan);
            files++;
        }
        summary = classes + " class entries and " + annotations + " annotation entries of " + files + " mod files";
        LOGGER.info("[Silicium] Released the mod scan index: {}", summary);
    }

    private static ModFile modFile(ModFileScanData data) {
        for (IModFileInfo info : data.getIModInfoData()) {
            if (info.getFile() instanceof ModFile file) {
                return file;
            }
        }
        return null;
    }

    public static void releaseUnused() {
        release(System.nanoTime() - UNUSED_NANOS);
    }

    public static void releaseUnusedAtIdle() {
        release(System.nanoTime() - IDLE_UNUSED_NANOS);
    }

    private static void release(long cutoff) {
        int files = 0;
        for (Rescan rescan : RELEASED) {
            if (rescan.releaseIfUnused(cutoff)) {
                files++;
            }
        }
        if (files > 0) {
            RE_RELEASES.addAndGet(files);
            LOGGER.info("[Silicium] Released the mod scan data of {} files scanned again earlier", files);
        }
    }

    public static int reReleases() {
        return RE_RELEASES.get();
    }

    private static final class Rescan {
        private final ModFile file;
        private volatile ModFileScanData result;
        LazyScanSet<ModFileScanData.ClassData> classSet;
        LazyScanSet<ModFileScanData.AnnotationData> annotationSet;

        synchronized boolean releaseIfUnused(long cutoff) {
            if (this.result == null || this.classSet == null || this.annotationSet == null) {
                return false;
            }
            boolean classes = !this.classSet.loaded() || this.classSet.releaseIfUnused(cutoff);
            boolean annotations = !this.annotationSet.loaded() || this.annotationSet.releaseIfUnused(cutoff);
            if (classes && annotations) {
                this.result = null;
                return true;
            }
            return false;
        }

        Rescan(ModFile file) {
            this.file = file;
        }

        private ModFileScanData result() {
            ModFileScanData scanned = this.result;
            if (scanned == null) {
                synchronized (this) {
                    scanned = this.result;
                    if (scanned == null) {
                        int rescans = RESCANS.incrementAndGet();
                        if (rescans <= LOGGED_RESCANS) {
                            LOGGER.info("[Silicium] Mod scan data of {} was requested after loading, scanning it again{}", this.file.getFileName(),
                                    rescans == LOGGED_RESCANS ? " (more files are not listed)" : "");
                        }
                        CallerSampler.record("mod scan data");
                        //? if >=1.21.9 {
                        /*this.result = scanned = new net.neoforged.fml.loading.modscan.Scanner(this.file).scan();
                        *///?} else {
                        this.result = scanned = this.file.compileContent();
                        //?}
                    }
                }
            }
            return scanned;
        }

        Set<ModFileScanData.ClassData> classes() {
            return this.result().getClasses();
        }

        Set<ModFileScanData.AnnotationData> annotations() {
            return this.result().getAnnotations();
        }
    }

    public static String summary() {
        return summary;
    }

    public static int rescans() {
        return RESCANS.get();
    }
}
//?} else {
/*// Fabric keeps no index of the mods' classes.
public final class ScanDataRelease {
    private ScanDataRelease() {
    }

    public static void releaseOnce() {
    }

    public static void releaseUnusedAtIdle() {
    }

    public static int reReleases() {
        return 0;
    }

    public static String summary() {
        return null;
    }

    public static int rescans() {
        return 0;
    }
}
*///?}
