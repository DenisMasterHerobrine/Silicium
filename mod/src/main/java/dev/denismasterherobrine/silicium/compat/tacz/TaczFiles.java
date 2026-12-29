package dev.denismasterherobrine.silicium.compat.tacz;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TaczFiles {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String MANAGER = "com.tacz.guns.resource.manager.JsonDataManager";
    private static final String ASSETS = "com.tacz.guns.client.resource.ClientAssetsManager";
    private static final int DELAY_TICKS = 20 * 60;
    private static final Map<Object, Set<ResourceLocation>> RELEASED = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, Map<ResourceLocation, Object>> AHEAD = Collections.synchronizedMap(new IdentityHashMap<>());
    private static int ticksLeft = -1;
    private static Access access;

    private record Access(MethodHandle instance, MethodHandle models, MethodHandle animations, MethodHandle files, MethodHandle prepare, MethodHandle parse) {
    }

    private TaczFiles() {
    }

    public static void indexesBuilt() {
        ticksLeft = Minecraft.getInstance().getConnection() != null ? DELAY_TICKS : -1;
    }

    public static void tick() {
        if (ticksLeft >= 0 && --ticksLeft < 0) {
            release();
        }
    }

    public static void loading(Object manager) {
        RELEASED.remove(manager);
        AHEAD.remove(manager);
    }

    public static void worldLeft() {
        ticksLeft = -1;
        if (RELEASED.isEmpty() || !FeatureManager.isEnabled(Feature.TACZ_COMPAT)) {
            return;
        }
        Map<Object, Set<ResourceLocation>> missing;
        synchronized (RELEASED) {
            missing = new IdentityHashMap<>(RELEASED);
        }
        Util.backgroundExecutor().execute(() -> missing.forEach((manager, ids) -> ids.parallelStream().forEach(id -> {
            if (RELEASED.get(manager) == ids) {
                Object read = read(manager, id);
                if (read != null) {
                    AHEAD.computeIfAbsent(manager, m -> new ConcurrentHashMap<>()).put(id, read);
                }
            }
        })));
    }

    public static Object missing(Object manager, ResourceLocation id) {
        Set<ResourceLocation> released = RELEASED.isEmpty() || id == null ? null : RELEASED.get(manager);
        if (released == null || !released.contains(id)) {
            return null;
        }
        Map<ResourceLocation, Object> ahead = AHEAD.get(manager);
        Object known = ahead != null ? ahead.get(id) : null;
        return known != null ? known : read(manager, id);
    }

    @SuppressWarnings("unchecked")
    public static void release() {
        if (!FeatureManager.isEnabled(Feature.TACZ_COMPAT)) {
            return;
        }
        try {
            Access a = access();
            Object assets = a.instance.invoke();
            int count = 0;
            for (MethodHandle field : List.of(a.models, a.animations)) {
                Object manager = field.invoke(assets);
                if (manager == null || !(a.files.invoke(manager) instanceof Map<?, ?> files)) {
                    continue;
                }
                Set<ResourceLocation> dropped = new HashSet<>();
                for (Object key : files.keySet()) {
                    if (key instanceof ResourceLocation id && !id.getPath().contains("attachment")) {
                        dropped.add(id);
                    }
                }
                Set<ResourceLocation> before = RELEASED.get(manager);
                Set<ResourceLocation> all = new HashSet<>(dropped);
                if (before != null) {
                    all.addAll(before);
                }
                RELEASED.put(manager, Set.copyOf(all));
                ((Map<ResourceLocation, ?>) files).keySet().removeAll(dropped);
                count += dropped.size();
            }
            AHEAD.clear();
            if (count > 0) {
                LOGGER.info("[Silicium] TaCZ: dropped {} parsed model and animation files, they are read again if needed", count);
            }
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.TACZ_COMPAT, "TaCZ's model files are kept differently: " + t);
        }
    }

    private static Object read(Object manager, ResourceLocation id) {
        try {
            Access a = access();
            Map<?, ?> parsed = (Map<?, ?>) a.prepare.invoke(manager, new OneFile(Minecraft.getInstance().getResourceManager(), id), InactiveProfiler.INSTANCE);
            Object json = parsed.get(id);
            return json == null ? null : a.parse.invoke(manager, json);
        } catch (Throwable t) {
            LOGGER.warn("[Silicium] TaCZ: could not read {} again", id, t);
            return null;
        }
    }

    private static synchronized Access access() throws ReflectiveOperationException {
        if (access == null) {
            ClassLoader loader = TaczFiles.class.getClassLoader();
            Class<?> assets = Class.forName(ASSETS, true, loader);
            Class<?> manager = Class.forName(MANAGER, true, loader);
            Class<?> json = Class.forName("com.google.gson.JsonElement", false, loader);
            MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
            access = new Access(lookup.findStaticGetter(assets, "INSTANCE", assets), lookup.findGetter(assets, "bedrockModel", manager),
                    lookup.findGetter(assets, "bedrockAnimation", manager), lookup.findGetter(manager, "dataMap", Map.class),
                    lookup.findVirtual(manager, "prepare", MethodType.methodType(Map.class, ResourceManager.class, ProfilerFiller.class)),
                    lookup.findVirtual(manager, "parseJson", MethodType.methodType(Object.class, json)));
        }
        return access;
    }

    private record OneFile(ResourceManager resources, ResourceLocation id) implements ResourceManager {
        @Override
        public Set<String> getNamespaces() {
            return this.resources.getNamespaces();
        }

        @Override
        public List<Resource> getResourceStack(ResourceLocation location) {
            return this.resources.getResourceStack(location);
        }

        @Override
        public Map<ResourceLocation, Resource> listResources(String folder, Predicate<ResourceLocation> filter) {
            Map<ResourceLocation, Resource> found = new HashMap<>();
            String start = folder + '/' + this.id.getPath();
            for (String suffix : List.of(".json", ".animation.json")) {
                ResourceLocation file = this.id.withPath(start + suffix);
                if (filter.test(file)) {
                    this.resources.getResource(file).ifPresent(resource -> found.put(file, resource));
                }
            }
            return found;
        }

        @Override
        public Map<ResourceLocation, List<Resource>> listResourceStacks(String folder, Predicate<ResourceLocation> filter) {
            Map<ResourceLocation, List<Resource>> found = new HashMap<>();
            this.listResources(folder, filter).keySet().forEach(file -> found.put(file, this.resources.getResourceStack(file)));
            return found;
        }

        @Override
        public Stream<PackResources> listPacks() {
            return this.resources.listPacks();
        }

        @Override
        public Optional<Resource> getResource(ResourceLocation location) {
            return this.resources.getResource(location);
        }
    }
}
