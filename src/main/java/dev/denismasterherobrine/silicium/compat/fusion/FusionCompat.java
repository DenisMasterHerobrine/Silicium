package dev.denismasterherobrine.silicium.compat.fusion;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FusionCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    static final String PACKAGE = "com.supermartijn642.fusion.";
    private static final String BASE_BAKED_MODEL = PACKAGE + "model.types.base.BaseBakedModel";
    private static final String TEXTURE_CONNECTIONS = PACKAGE + "texture.types.connecting.TextureConnections";
    private static final String QUAD_PROCESSOR = PACKAGE + "api.texture.custom.QuadProcessor";

    private static volatile boolean pending;
    private static final Map<Class<?>, ProcessorLayout> PROCESSORS = new HashMap<>();
    private static final Map<Class<?>, List<Field>> REFERENCE_FIELDS = new HashMap<>();
    private static volatile String lastSummary;

    private FusionCompat() {
    }

    public static void reloaded() {
        pending = true;
    }

    public static void runPending() {
        if (!pending) {
            return;
        }
        pending = false;
        if (!FeatureManager.isEnabled(Feature.FUSION_COMPAT)) {
            return;
        }
        Background.execute(FusionCompat::run);
    }

    private static void run() {
        try {
            long start = System.nanoTime();
            Map<?, BakedModel> registry = Minecraft.getInstance().getModelManager().getModelBakery().getBakedTopLevelModels();
            Set<Object> models = Collections.newSetFromMap(new IdentityHashMap<>());
            for (BakedModel model : List.copyOf(registry.values())) {
                if (model != null && isBaseModel(model.getClass())) {
                    models.add(model);
                }
            }
            if (models.isEmpty()) {
                return;
            }
            ModelLayout layout = ModelLayout.find(models.iterator().next().getClass());
            if (layout == null) {
                FeatureManager.disableAtRuntime(Feature.FUSION_COMPAT, "Fusion's model classes do not have the expected structure");
                return;
            }
            Sharing sharing = new Sharing();
            List<BakedQuad> cachedQuads = new ArrayList<>();
            int quads = 0;
            Set<BakedQuad> seenQuads = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Object model : models) {
                for (Object quad : layout.quads(model)) {
                    quads++;
                    layout.collectCachedQuads(layout.quadAccess(quad), 0, seenQuads, cachedQuads);
                    Object processor = layout.processor(quad);
                    if (processor != null) {
                        ProcessorLayout processorLayout = processorLayout(processor.getClass());
                        if (processorLayout != null) {
                            processorLayout.share(processor, sharing);
                        }
                        layout.collectCachedQuads(processor, 0, seenQuads, cachedQuads);
                    }
                }
            }
            String summary = String.format(java.util.Locale.ROOT,
                    "%d models, %d quads; shared %d tile sets, %d connection masks, %d keys (%d distinct objects kept) in %d ms",
                    models.size(), quads, sharing.bitSetsShared, sharing.connectionsShared, sharing.keysShared,
                    sharing.bitSets.size() + sharing.connections.size() + sharing.keys.size(),
                    (System.nanoTime() - start) / 1_000_000L);
            lastSummary = summary;
            LOGGER.info("[Silicium] Fusion models: {}", summary);
            if (!cachedQuads.isEmpty()) {
                QuadCompression.compressAdditional(cachedQuads, "Fusion models");
            }
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.FUSION_COMPAT, "optimizing Fusion's models failed: " + t);
        }
    }

    public static String lastSummary() {
        return lastSummary;
    }

    private static boolean isBaseModel(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().equals(BASE_BAKED_MODEL)) {
                return true;
            }
        }
        return false;
    }

    private static synchronized ProcessorLayout processorLayout(Class<?> type) {
        if (PROCESSORS.containsKey(type)) {
            return PROCESSORS.get(type);
        }
        ProcessorLayout layout = ProcessorLayout.find(type);
        PROCESSORS.put(type, layout);
        if (layout != null) {
            LOGGER.debug("[Silicium] Fusion processor {}: {}", type.getName(), layout);
        }
        return layout;
    }

    static final class Sharing {
        final Map<BitSet, BitSet> bitSets = new HashMap<>();
        final Map<Integer, Object> connections = new HashMap<>();
        final Map<Object, Object> keys = new HashMap<>();
        int bitSetsShared;
        int connectionsShared;
        int keysShared;
    }

    private record ModelLayout(Field quads, Method all, Method quad, Method processor, Map<Class<?>, Field> caches) {
        static ModelLayout find(Class<?> modelClass) throws ReflectiveOperationException {
            Class<?> base = modelClass;
            while (base != null && !base.getName().equals(BASE_BAKED_MODEL)) {
                base = base.getSuperclass();
            }
            if (base == null) {
                return null;
            }
            Field quads = null;
            for (Field field : base.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType().isRecord()
                        && field.getType().getName().startsWith(BASE_BAKED_MODEL + "$")) {
                    quads = field;
                }
            }
            if (quads == null) {
                return null;
            }
            quads.setAccessible(true);
            Method all = method(quads.getType(), "all", List.class);
            Class<?> quadRecord = null;
            for (Class<?> nested : base.getDeclaredClasses()) {
                if (nested.isRecord() && nested.getSimpleName().equals("Quad")) {
                    quadRecord = nested;
                }
            }
            if (all == null || quadRecord == null) {
                return null;
            }
            Method quad = method(quadRecord, "quad", null);
            Method processor = method(quadRecord, "processor", null);
            if (quad == null || processor == null) {
                return null;
            }
            return new ModelLayout(quads, all, quad, processor, new HashMap<>());
        }

        List<?> quads(Object model) throws ReflectiveOperationException {
            Object holder = this.quads.get(model);
            return holder != null && this.all.invoke(holder) instanceof List<?> list ? list : List.of();
        }

        Object processor(Object quad) throws ReflectiveOperationException {
            return this.processor.invoke(quad);
        }

        Object quadAccess(Object quad) throws ReflectiveOperationException {
            return this.quad.invoke(quad);
        }

        void collectCachedQuads(Object object, int depth, Set<BakedQuad> seen, List<BakedQuad> out) throws ReflectiveOperationException {
            if (object == null || depth > 2) {
                return;
            }
            if (object instanceof Object[] array) {
                for (Object element : array) {
                    this.collectCachedQuads(element, depth + 1, seen, out);
                }
                return;
            }
            Class<?> type = object.getClass();
            Field cache = this.cacheFieldOf(type);
            if (cache != null) {
                if (cache.get(object) instanceof BakedQuad baked && seen.add(baked)) {
                    out.add(baked);
                }
                return;
            }
            if (!type.getName().startsWith(PACKAGE) || depth == 2) {
                return;
            }
            for (Field field : this.referenceFields(type)) {
                Object value = field.get(object);
                if (value != null && (value instanceof Object[] || value.getClass().getName().startsWith(PACKAGE))) {
                    this.collectCachedQuads(value, depth + 1, seen, out);
                }
            }
        }

        private Field cacheFieldOf(Class<?> type) {
            synchronized (this.caches) {
                return this.caches.computeIfAbsent(type, ModelLayout::cacheField);
            }
        }

        private List<Field> referenceFields(Class<?> type) {
            synchronized (REFERENCE_FIELDS) {
                return REFERENCE_FIELDS.computeIfAbsent(type, t -> {
                    List<Field> fields = new ArrayList<>();
                    for (Field field : t.getDeclaredFields()) {
                        if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                            try {
                                field.setAccessible(true);
                                fields.add(field);
                            } catch (RuntimeException ignored) {
                                // Not readable: skip it
                            }
                        }
                    }
                    return fields;
                });
            }
        }

        private static Field cacheField(Class<?> type) {
            if (!type.getName().startsWith(PACKAGE)) {
                return null;
            }
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType() == BakedQuad.class) {
                    field.setAccessible(true);
                    return field;
                }
            }
            return null;
        }

        private static Method method(Class<?> type, String name, Class<?> returnType) {
            try {
                Method method = type.getDeclaredMethod(name);
                if (returnType != null && !returnType.isAssignableFrom(method.getReturnType())) {
                    return null;
                }
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException e) {
                return null;
            }
        }
    }

    private record ProcessorLayout(List<Field> bitSets, Field connections, List<Field> connectionBits, Field key) {
        static ProcessorLayout find(Class<?> type) {
            if (!type.getName().startsWith(PACKAGE) || !implementsQuadProcessor(type)) {
                return null;
            }
            List<Field> bitSets = new ArrayList<>();
            Field connections = null;
            Field key = null;
            for (Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)) {
                    continue;
                }
                Class<?> fieldType = field.getType();
                if (fieldType == BitSet.class) {
                    bitSets.add(field);
                } else if (fieldType.getName().equals(TEXTURE_CONNECTIONS)) {
                    connections = field;
                } else if (fieldType.isRecord() && fieldType.getName().startsWith(PACKAGE)
                        && fieldType.getSimpleName().endsWith("Key")) {
                    key = field;
                }
            }
            if (!bitSets.isEmpty() && !FusionBitSetCheck.onlyRead(type, bitSets)) {
                bitSets.clear();
            }
            List<Field> connectionBits = connections != null ? connectionBits(connections.getType()) : null;
            if (connectionBits == null) {
                connections = null;
            }
            if (bitSets.isEmpty() && connections == null && key == null) {
                return null;
            }
            for (Field field : bitSets) {
                field.setAccessible(true);
            }
            if (connections != null) {
                connections.setAccessible(true);
            }
            if (key != null) {
                key.setAccessible(true);
            }
            return new ProcessorLayout(List.copyOf(bitSets), connections, connectionBits, key);
        }

        private static List<Field> connectionBits(Class<?> type) {
            if (!Modifier.isFinal(type.getModifiers())) {
                return null;
            }
            List<Field> bits = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (field.getType() != boolean.class || !Modifier.isFinal(field.getModifiers())) {
                    return null;
                }
                field.setAccessible(true);
                bits.add(field);
            }
            return bits.isEmpty() || bits.size() > 30 ? null : bits;
        }

        private static boolean implementsQuadProcessor(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Class<?> i : c.getInterfaces()) {
                    if (i.getName().equals(QUAD_PROCESSOR)) {
                        return true;
                    }
                }
            }
            return false;
        }

        void share(Object processor, Sharing sharing) throws ReflectiveOperationException {
            for (Field field : this.bitSets) {
                if (field.get(processor) instanceof BitSet bits) {
                    BitSet canonical = sharing.bitSets.putIfAbsent(bits, bits);
                    if (canonical != null && canonical != bits) {
                        field.set(processor, canonical);
                        sharing.bitSetsShared++;
                    }
                }
            }
            if (this.connections != null) {
                Object value = this.connections.get(processor);
                if (value != null) {
                    int mask = 0;
                    for (int i = 0; i < this.connectionBits.size(); i++) {
                        if (this.connectionBits.get(i).getBoolean(value)) {
                            mask |= 1 << i;
                        }
                    }
                    Object canonical = sharing.connections.putIfAbsent(mask, value);
                    if (canonical != null && canonical != value) {
                        this.connections.set(processor, canonical);
                        sharing.connectionsShared++;
                    }
                }
            }
            if (this.key != null) {
                Object value = this.key.get(processor);
                if (value != null) {
                    Object canonical = sharing.keys.putIfAbsent(value, value);
                    if (canonical != null && canonical != value) {
                        this.key.set(processor, canonical);
                        sharing.keysShared++;
                    }
                }
            }
        }
    }
}
