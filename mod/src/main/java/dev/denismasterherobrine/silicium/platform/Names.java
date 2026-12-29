package dev.denismasterherobrine.silicium.platform;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
//? if fabric {
/*import net.fabricmc.loader.api.FabricLoader;
*///?} elif forge {
/*import net.minecraftforge.fml.loading.FMLLoader;
*///?}

// The running game's names for the names in the sources. Fabric (before 26.1) and Forge 1.20.1 rename the game's code;
// every name used in a string must go through here and be listed in mod/names.txt. Must not reference game classes.
public final class Names {
    private static final String RESOURCE = "/silicium-names.txt";
    private static final Map<String, String> TYPES = new HashMap<>();
    private static final Map<String, String> SOURCES = new HashMap<>();
    private static final Map<String, String> FIELDS = new HashMap<>();
    private static final Map<String, Set<String>> METHODS = new HashMap<>();
    private static final boolean RENAMED = read();

    private Names() {
    }

    public static String type(String name) {
        return RENAMED ? TYPES.getOrDefault(name, name) : name;
    }

    public static String field(String owner, String name) {
        return RENAMED ? FIELDS.getOrDefault(owner + '.' + name, name) : name;
    }

    // Overloads can have different names in the running game.
    public static Set<String> methods(String owner, String name) {
        return RENAMED ? METHODS.getOrDefault(owner + '.' + name, Set.of(name)) : Set.of(name);
    }

    // The same with owners already given as names of the running game.
    public static String runtimeField(String name, String... owners) {
        for (String owner : owners) {
            String source = SOURCES.get(owner);
            if (source != null) {
                return field(source, name);
            }
        }
        return name;
    }

    public static String runtimeMethod(String name, String... owners) {
        for (String owner : owners) {
            String source = SOURCES.get(owner);
            if (source != null) {
                return methods(source, name).iterator().next();
            }
        }
        return name;
    }

    // owner is the name in the sources, which type.getName() is not in a renamed game.
    public static Field declaredField(Class<?> type, String owner, String name) throws NoSuchFieldException {
        return type.getDeclaredField(field(owner, name));
    }

    private static boolean gameIsRenamed() {
        //? if fabric {
        /*return FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace().equals("intermediary");
        *///?} elif forge {
        /*return FMLLoader.isProduction();
        *///?} else {
        return false;
        //?}
    }

    private static boolean read() {
        if (!gameIsRenamed()) {
            return false;
        }
        try (InputStream in = Names.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IOException(RESOURCE + " is missing");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] part = line.split(" ");
                switch (part[0]) {
                    case "C" -> {
                        TYPES.put(part[1], part[2]);
                        SOURCES.put(part[2], part[1]);
                    }
                    case "F" -> FIELDS.put(part[1], part[2]);
                    case "M" -> METHODS.computeIfAbsent(part[1], k -> new HashSet<>()).add(part[2]);
                    default -> throw new IOException("unexpected line: " + line);
                }
            }
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("Silicium").error("[Silicium] Could not read the names of the running game; checks of other mods will not find anything", e);
        }
        return true;
    }
}
