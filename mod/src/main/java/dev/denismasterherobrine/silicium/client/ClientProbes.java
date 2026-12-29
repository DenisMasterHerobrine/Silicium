package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.report.Probes;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
//? if <26.4 {
import net.minecraft.client.renderer.texture.DynamicTexture;
//?}
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.language.ClientLanguage;
//? if models && neoforge {
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.SimpleBakedModel;
//?}
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;

final class ClientProbes {
    private ClientProbes() {
    }

    static void addFigures(Map<String, Object> result) {
        Minecraft minecraft = Minecraft.getInstance();
        Probes.guard(result, "textures", () -> textures(minecraft.getTextureManager(), result));
        //? if models && neoforge {
        Probes.guard(result, "models", () -> models(minecraft.getModelManager(), result));
        //?}
        Probes.guard(result, "language", () -> language(result));
        Probes.addLightFigures(result, "client", minecraft.level, minecraft.level != null ? minecraft.level.getLightEngine() : null);
    }

    private static void textures(TextureManager manager, Map<String, Object> result) throws ReflectiveOperationException {
        Map<?, ?> byPath = (Map<?, ?>) Probes.field(TextureManager.class, "byPath").get(manager);
        long atlasBytes = 0;
        long dynamicBytes = 0;
        long spritePixels = 0;
        long atlasPixels = 0;
        int atlases = 0;
        Field width = Probes.field(TextureAtlas.class, "width");
        Field height = Probes.field(TextureAtlas.class, "height");
        //? if >=1.21.11 {
        /*Field mipLevel = Probes.field(TextureAtlas.class, "maxMipLevel");
        *///?} else {
        Field mipLevel = Probes.field(TextureAtlas.class, "mipLevel");
        //?}
        for (Object texture : new ArrayList<>(byPath.values())) {
            if (texture instanceof TextureAtlas atlas) {
                int w = width.getInt(atlas);
                int h = height.getInt(atlas);
                atlasBytes += mipChainBytes(w, h, mipLevel.getInt(atlas));
                atlasPixels += (long) w * h;
                for (TextureAtlasSprite sprite : Game.sprites(atlas)) {
                    SpriteContents contents = sprite.contents();
                    spritePixels += (long) contents.width() * contents.height();
                }
                atlases++;
            }
            //? if <26.4 {
            if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
                dynamicBytes += (long) dynamic.getPixels().getWidth() * dynamic.getPixels().getHeight() * 4;
            }
            //?}
        }
        result.put("gpuAtlasBytes", atlasBytes);
        result.put("gpuDynamicTextureBytes", dynamicBytes);
        result.put("gpuTextureCount", byPath.size());
        result.put("atlasCount", atlases);
        result.put("atlasFillPercent", atlasPixels > 0 ? Math.round(spritePixels * 1000.0 / atlasPixels) / 10.0 : -1);
    }

    private static long mipChainBytes(int width, int height, int levels) {
        long bytes = 0;
        for (int level = 0; level <= levels; level++) {
            bytes += (long) Math.max(1, width >> level) * Math.max(1, height >> level) * 4;
        }
        return bytes;
    }

    //? if models && neoforge {
    private static void models(ModelManager manager, Map<String, Object> result) throws ReflectiveOperationException {
        Map<?, ?> registry = (Map<?, ?>) Probes.field(ModelManager.class, "bakedRegistry").get(manager);
        Field unculled = Probes.field(SimpleBakedModel.class, "unculledFaces");
        Field culled = Probes.field(SimpleBakedModel.class, "culledFaces");
        Field[] other = {Probes.field(SimpleBakedModel.class, "hasAmbientOcclusion"), Probes.field(SimpleBakedModel.class, "isGui3d"),
                Probes.field(SimpleBakedModel.class, "usesBlockLight"), Probes.field(SimpleBakedModel.class, "particleIcon"),
                Probes.field(SimpleBakedModel.class, "transforms"), Probes.field(SimpleBakedModel.class, "overrides"),
                Probes.field(SimpleBakedModel.class, "blockRenderTypes"), Probes.field(SimpleBakedModel.class, "itemRenderTypes"),
                Probes.field(SimpleBakedModel.class, "fabulousItemRenderTypes")};
        Map<BakedModel, Boolean> distinctObjects = new IdentityHashMap<>();
        Map<ModelKey, Integer> shapes = new HashMap<>();
        int simple = 0;
        for (Object value : registry.values()) {
            if (!(value instanceof BakedModel model) || distinctObjects.put(model, Boolean.TRUE) != null) {
                continue;
            }
            if (model.getClass() != SimpleBakedModel.class) {
                continue;
            }
            simple++;
            List<Object> parts = new ArrayList<>();
            parts.add(new IdentityList((List<?>) unculled.get(model)));
            Map<?, ?> faces = (Map<?, ?>) culled.get(model);
            for (Direction direction : Direction.values()) {
                parts.add(new IdentityList((List<?>) faces.get(direction)));
            }
            for (Field field : other) {
                Object part = field.get(model);
                parts.add(part instanceof Boolean ? part : new Identity(part));
            }
            shapes.merge(new ModelKey(parts), 1, Integer::sum);
        }
        result.put("bakedModelObjects", distinctObjects.size());
        result.put("simpleBakedModels", simple);
        result.put("simpleBakedModelsDistinct", shapes.size());
    }
    //?}

    private static void language(Map<String, Object> result) throws ReflectiveOperationException {
        if (!(Language.getInstance() instanceof ClientLanguage language)) {
            return;
        }
        Map<?, ?> storage = (Map<?, ?>) Probes.field(ClientLanguage.class, "storage").get(language);
        long chars = 0;
        for (Map.Entry<?, ?> entry : storage.entrySet()) {
            chars += String.valueOf(entry.getKey()).length() + String.valueOf(entry.getValue()).length();
        }
        result.put("languageEntries", storage.size());
        result.put("languageChars", chars);
    }

    private record IdentityList(List<?> list) {
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof IdentityList other) || (list == null) != (other.list == null)) {
                return false;
            }
            if (list == null) {
                return true;
            }
            if (list.size() != other.list.size()) {
                return false;
            }
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i) != other.list.get(i)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            if (list == null) {
                return 0;
            }
            int hash = 1;
            for (Object element : list) {
                hash = hash * 31 + System.identityHashCode(element);
            }
            return hash;
        }
    }

    private record Identity(Object value) {
        @Override
        public boolean equals(Object o) {
            return o instanceof Identity other && other.value == value;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(value);
        }
    }

    private record ModelKey(List<Object> parts) {
        @Override
        public boolean equals(Object o) {
            return o instanceof ModelKey other && Objects.equals(parts, other.parts);
        }

        @Override
        public int hashCode() {
            return parts.hashCode();
        }
    }
}
