package dev.denismasterherobrine.silicium.compat.extrasounds;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.compat.extrasounds.SoundManagerAccess;
import dev.denismasterherobrine.silicium.mixin.compat.extrasounds.SoundPreparationsAccess;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundEventRegistration;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SharedSounds {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String LOADER = "dev.arbor.extrasoundsnext.mapping.SoundPackLoader";
    private static final String NAMESPACE = "extrasounds";
    private static final String PREFIX = "silicium/shared/";

    private static final class Group {
        final ResourceLocation shared;
        final JsonElement content;
        final Group refersTo;
        final List<ResourceLocation> building = new ArrayList<>();
        final List<ResourceLocation> buildingTargets = new ArrayList<>();
        ResourceLocation[] events;
        ResourceLocation[] targets;
        boolean referredTo;
        WeighedSoundEvents sounds;

        Group(ResourceLocation shared, JsonElement content, Group refersTo) {
            this.shared = shared;
            this.content = content;
            this.refersTo = refersTo;
        }

        void finish() {
            this.events = this.building.toArray(new ResourceLocation[0]);
            this.targets = this.buildingTargets.toArray(new ResourceLocation[0]);
            this.building.clear();
            this.buildingTargets.clear();
        }
    }

    private static volatile List<Group> groups = List.of();
    private static final Map<WeighedSoundEvents, Group> current = Collections.synchronizedMap(new IdentityHashMap<>());

    private SharedSounds() {
    }

    public static void built() {
        if (!FeatureManager.isEnabled(Feature.EXTRASOUNDS_COMPAT)) {
            return;
        }
        try {
            Class<?> loader = Class.forName(LOADER, false, SharedSounds.class.getClassLoader());
            Field generated = loader.getField("GENERATED_SOUNDS");
            if (!(generated.get(null) instanceof JsonObject all) || all.size() == 0) {
                return;
            }
            Map<String, ResourceLocation> names = new HashMap<>();
            if (loader.getField("CUSTOM_SOUND_EVENT").get(null) instanceof Map<?, ?> events) {
                for (Object key : events.keySet()) {
                    if (key instanceof ResourceLocation name && name.getNamespace().equals(NAMESPACE)) {
                        names.put(name.getPath(), name);
                    }
                }
            }
            List<Group> result = share(all, names);
            generated.set(null, new JsonObject());
            groups = result;
            LOGGER.info("[Silicium] ExtraSounds: {} sound events share {} different sounds", all.size(), result.size());
        } catch (ReflectiveOperationException | RuntimeException e) {
            groups = List.of();
            FeatureManager.disableAtRuntime(Feature.EXTRASOUNDS_COMPAT, "ExtraSounds' sounds are not as expected: " + e);
        }
    }

    private static List<Group> share(JsonObject all, Map<String, ResourceLocation> names) {
        List<Group> result = new ArrayList<>();
        Map<JsonElement, Group> byContent = new HashMap<>();
        Map<String, Group> groupOf = new HashMap<>();
        Map<String, JsonElement> referring = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : all.entrySet()) {
            String target = reference(entry.getValue(), all);
            if (target != null && reference(all.get(target), all) == null) {
                referring.put(entry.getKey(), entry.getValue());
                continue;
            }
            Group group = byContent.computeIfAbsent(entry.getValue(), content -> add(result, content, null));
            group.building.add(name(entry.getKey(), names));
            groupOf.put(entry.getKey(), group);
        }
        record Reference(Group group, JsonElement content) {
        }
        Map<Reference, Group> byReference = new HashMap<>();
        referring.forEach((key, content) -> {
            String target = onlyEvent(content);
            Group refersTo = groupOf.get(target);
            JsonElement general = withEvent(content, refersTo.shared);
            Group group = byReference.computeIfAbsent(new Reference(refersTo, general), r -> add(result, general, refersTo));
            refersTo.referredTo = true;
            group.building.add(name(key, names));
            group.buildingTargets.add(name(target, names));
        });
        result.forEach(Group::finish);
        return List.copyOf(result);
    }

    private static Group add(List<Group> result, JsonElement content, Group refersTo) {
        Group group = new Group(ResourceLocation.fromNamespaceAndPath(NAMESPACE, PREFIX + result.size()), content, refersTo);
        result.add(group);
        return group;
    }

    private static ResourceLocation name(String key, Map<String, ResourceLocation> names) {
        ResourceLocation name = names.get(key);
        return name != null ? name : ResourceLocation.fromNamespaceAndPath(NAMESPACE, key);
    }

    private static String reference(JsonElement content, JsonObject all) {
        String event = onlyEvent(content);
        return event != null && all.has(event) ? event : null;
    }

    private static String onlyEvent(JsonElement content) {
        JsonObject sound = onlySound(content);
        if (sound == null || !(sound.get("type") instanceof JsonPrimitive type) || !type.getAsString().equals("event")
                || !(sound.get("name") instanceof JsonPrimitive name)) {
            return null;
        }
        String event = name.getAsString();
        return event.startsWith(NAMESPACE + ':') ? event.substring(NAMESPACE.length() + 1) : null;
    }

    private static JsonObject onlySound(JsonElement content) {
        return content instanceof JsonObject object && object.get("sounds") instanceof JsonArray sounds && sounds.size() == 1
                && sounds.get(0) instanceof JsonObject sound ? sound : null;
    }

    private static JsonElement withEvent(JsonElement content, ResourceLocation event) {
        JsonElement copy = content.deepCopy();
        onlySound(copy).addProperty("name", event.toString());
        return copy;
    }

    public static void register(SoundPreparationsAccess preparations) {
        current.clear();
        List<Group> all = groups;
        if (all.isEmpty()) {
            return;
        }
        Map<ResourceLocation, WeighedSoundEvents> registry = preparations.silicium$registry();
        for (Group group : all) {
            preparations.silicium$handleRegistration(group.shared, parse(group.content));
            WeighedSoundEvents sounds = group.referredTo ? registry.get(group.shared) : registry.remove(group.shared);
            for (ResourceLocation event : group.events) {
                registry.put(event, sounds);
            }
            group.sounds = sounds;
        }
        all.forEach(group -> current.put(group.sounds, group));
    }

    public static void beforeRegistration(SoundPreparationsAccess preparations, ResourceLocation event, SoundEventRegistration registration) {
        if (current.isEmpty() || registration.isReplace()) {
            return;
        }
        WeighedSoundEvents sounds = preparations.silicium$registry().get(event);
        Group group = sounds != null ? current.get(sounds) : null;
        if (group != null) {
            for (int i = 0; i < group.events.length; i++) {
                if (group.events[i].equals(event)) {
                    unshare(preparations, group, i);
                    return;
                }
            }
        }
    }

    public static void registered(SoundPreparationsAccess preparations) {
        if (current.isEmpty()) {
            return;
        }
        Map<ResourceLocation, WeighedSoundEvents> registry = preparations.silicium$registry();
        for (Group group : groups) {
            if (group.refersTo != null) {
                for (int i = 0; i < group.events.length; i++) {
                    if (registry.get(group.targets[i]) != group.refersTo.sounds && registry.get(group.events[i]) == group.sounds) {
                        unshare(preparations, group, i);
                    }
                }
            }
        }
        current.clear();
        groups.forEach(group -> group.sounds = null);
    }

    private static void unshare(SoundPreparationsAccess preparations, Group group, int i) {
        preparations.silicium$registry().remove(group.events[i]);
        preparations.silicium$handleRegistration(group.events[i],
                parse(group.refersTo != null ? withEvent(group.content, group.targets[i]) : group.content));
    }

    private static SoundEventRegistration parse(JsonElement content) {
        return SoundManagerAccess.silicium$gson().fromJson(content, SoundEventRegistration.class);
    }
}
