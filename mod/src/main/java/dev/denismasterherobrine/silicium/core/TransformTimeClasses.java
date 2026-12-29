package dev.denismasterherobrine.silicium.core;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class TransformTimeClasses {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String ROOT = "dev/denismasterherobrine/silicium/";
    private static final String[] PLAIN = {"java/", "javax/", "jdk/", "org/objectweb/asm/", "org/spongepowered/",
            "org/slf4j/", "net/neoforged/fml/", "net/neoforged/neoforgespi/", "cpw/mods/", "net/fabricmc/loader/",
            "com/sun/", "sun/", ROOT};

    private record ClassRefs(List<String> supertypes, Set<String> classes) {
    }

    private TransformTimeClasses() {
    }

    static int[] preload(Class<?>... roots) {
        long start = System.nanoTime();
        ClassLoader loader = TransformTimeClasses.class.getClassLoader();
        Set<String> seen = new HashSet<>();
        Deque<String> pending = new ArrayDeque<>();
        for (Class<?> root : roots) {
            pending.add(root.getName().replace('.', '/'));
        }
        //? if fabric {
        /*others(LOGGING, loader, seen);
        *///?}
        int loaded = 0;
        int initialized = 0;
        List<String> skipped = new ArrayList<>();
        while (!pending.isEmpty()) {
            String name = pending.poll();
            if (!name.startsWith(ROOT) || name.startsWith(ROOT + "mixin/") || !seen.add(name)) {
                continue;
            }
            ClassRefs refs = read(name);
            if (name.equals(ROOT + "core/SiliciumBootstrap") && refs != null) {
                // Being initialized by the caller: only what it uses
                pending.addAll(refs.classes());
                continue;
            }
            if (refs == null || !refs.supertypes().stream().allMatch(TransformTimeClasses::plain)) {
                skipped.add(name);
                continue;
            }
            pending.addAll(refs.classes());
            //? if fabric {
            /*others(refs.classes(), loader, seen);
            *///?}
            boolean initialize = refs.classes().stream().allMatch(TransformTimeClasses::plain);
            try {
                Class.forName(name.replace('/', '.'), initialize, loader);
                loaded++;
                if (initialize) {
                    initialized++;
                }
            } catch (ClassNotFoundException | LinkageError e) {
                LOGGER.debug("[Silicium] Could not load {} early", name, e);
            }
        }
        LOGGER.debug("[Silicium] Loaded {} classes used during class transformation ({} initialized) in {} ms{}", loaded,
                initialized, (System.nanoTime() - start) / 1_000_000, skipped.isEmpty() ? "" : "; left out: " + skipped);
        return new int[] {loaded, skipped.size()};
    }

    // Fabric's class loader takes the same way for the classes of the loader and the libraries, which other mods' plugins use too.
    //? if fabric {
    /*// The first message with an argument needs these.
    private static final Set<String> LOGGING = Set.of("org/apache/logging/log4j/message/ReusableParameterizedMessage",
            "org/apache/logging/log4j/message/ParameterFormatter", "org/apache/logging/log4j/message/ParameterFormatter$MessagePatternAnalysis");

    private static void others(Set<String> classes, ClassLoader loader, Set<String> seen) {
        for (String name : classes) {
            if (!name.startsWith("java/") && !name.startsWith(ROOT) && (plain(name) || LOGGING.contains(name)) && seen.add(name)) {
                try {
                    Class.forName(name.replace('/', '.'), false, loader);
                } catch (ClassNotFoundException | LinkageError e) {
                    LOGGER.debug("[Silicium] Could not load {} early", name, e);
                }
            }
        }
    }
    *///?}

    private static boolean plain(String name) {
        for (String prefix : PLAIN) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static ClassRefs read(String name) {
        String resource = name + ".class";
        Module module = TransformTimeClasses.class.getModule();
        try (InputStream stream = module.isNamed() ? module.getResourceAsStream(resource)
                : TransformTimeClasses.class.getClassLoader().getResourceAsStream(resource)) {
            if (stream == null) {
                return null;
            }
            DataInputStream in = new DataInputStream(stream);
            in.readInt(); // magic
            in.readInt(); // version
            int count = in.readUnsignedShort();
            String[] utf8 = new String[count];
            int[] classNames = new int[count];
            for (int i = 1; i < count; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8[i] = in.readUTF();
                    case 7 -> classNames[i] = in.readUnsignedShort();
                    case 8, 16, 19, 20 -> in.readUnsignedShort();
                    case 15 -> in.skipNBytes(3);
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> in.readInt();
                    case 5, 6 -> {
                        in.readLong();
                        i++; // takes two entries
                    }
                    default -> throw new IOException("unknown constant pool tag " + tag);
                }
            }
            in.readUnsignedShort(); // access
            int self = in.readUnsignedShort();
            List<String> supertypes = new ArrayList<>();
            int superclass = in.readUnsignedShort();
            if (superclass != 0) {
                supertypes.add(utf8[classNames[superclass]]);
            }
            int interfaces = in.readUnsignedShort();
            for (int i = 0; i < interfaces; i++) {
                supertypes.add(utf8[classNames[in.readUnsignedShort()]]);
            }
            Set<String> classes = new HashSet<>();
            for (int i = 1; i < count; i++) {
                if (classNames[i] != 0 && i != self) {
                    String referenced = utf8[classNames[i]];
                    int element = referenced.lastIndexOf('[') + 1;
                    if (element > 0) {
                        referenced = referenced.charAt(element) == 'L' ? referenced.substring(element + 1, referenced.length() - 1) : null;
                    }
                    if (referenced != null) {
                        classes.add(referenced);
                    }
                }
            }
            return new ClassRefs(supertypes, classes);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[Silicium] Could not read {}", resource, e);
            return null;
        }
    }
}
