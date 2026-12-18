package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.model.BlockGeometryBakingContextAccess;
import dev.denismasterherobrine.silicium.mixin.model.BlockModelAccess;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverride;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.Direction;

public final class ModelFingerprint {
    private ModelFingerprint() {
    }

    public static final AtomicLong RECORDING_NANOS = new AtomicLong();

    public static boolean tracking() {
        FeatureManager.Status status = FeatureManager.peek(Feature.MODEL_BAKERY_TRIM);
        return status == null || status.enabled();
    }

    public static long of(UnbakedModel model) {
        if (model == null) {
            return 1L;
        }
        long h = model.getClass().getName().hashCode();
        if (model instanceof BlockModel blockModel) {
            BlockModelAccess own = (BlockModelAccess) blockModel;
            h = mix(h, Objects.hashCode(blockModel.getParentLocation()));
            for (BlockElement element : own.silicium$ownElements()) {
                h = mix(h, element(element));
            }
            long textures = 0;
            for (Map.Entry<String, ?> texture : blockModel.textureMap.entrySet()) {
                textures += mix(texture.getKey().hashCode(), Objects.hashCode(texture.getValue()));
            }
            h = mix(h, textures);
            h = mix(h, Objects.hashCode(blockModel.hasAmbientOcclusion));
            h = mix(h, Objects.hashCode(own.silicium$ownGuiLight()));
            h = mix(h, transforms(own.silicium$ownTransforms()));
            for (ItemOverride override : own.silicium$ownOverrides()) {
                h = mix(h, Objects.hashCode(override.getModel()));
                h = mix(h, System.identityHashCode(override));
            }
            BlockGeometryBakingContextAccess context = (BlockGeometryBakingContextAccess) (Object) blockModel.customData;
            h = mix(h, System.identityHashCode(context.silicium$ownGeometry()));
            h = mix(h, Objects.hashCode(context.silicium$ownRootTransform()));
            h = mix(h, Objects.hashCode(context.silicium$ownRenderTypeHint()));
            h = mix(h, context.silicium$ownGui3d() ? 1 : 0);
        } else if (model instanceof MultiVariant multiVariant) {
            h = variants(h, multiVariant);
        } else if (model instanceof MultiPart multiPart) {
            for (Selector selector : multiPart.getSelectors()) {
                h = mix(h, System.identityHashCode(selector));
                h = variants(h, selector.getVariant());
            }
        } else {
            h = mix(h, System.identityHashCode(model));
        }
        return h == 0 ? 1 : h;
    }

    private static long variants(long h, MultiVariant variants) {
        List<Variant> list = variants.getVariants();
        h = mix(h, list.size());
        for (Variant variant : list) {
            h = mix(h, System.identityHashCode(variant));
        }
        return h;
    }

    private static long element(BlockElement element) {
        long h = mix(Objects.hashCode(element.from), Objects.hashCode(element.to));
        h = mix(h, Objects.hashCode(element.rotation));
        h = mix(h, element.shade ? 1 : 0);
        h = mix(h, Objects.hashCode(element.getFaceData()));
        for (Map.Entry<Direction, BlockElementFace> entry : element.faces.entrySet()) {
            BlockElementFace face = entry.getValue();
            h = mix(h, entry.getKey().ordinal());
            h = mix(h, Objects.hashCode(face.cullForDirection()));
            h = mix(h, face.tintIndex());
            h = mix(h, Objects.hashCode(face.texture()));
            h = mix(h, face.uv() != null ? Arrays.hashCode(face.uv().uvs) * 31 + face.uv().rotation : 0);
            h = mix(h, Objects.hashCode(face.faceData()));
        }
        return h;
    }

    private static long transforms(ItemTransforms transforms) {
        if (transforms == null) {
            return 0;
        }
        long h = Objects.hash(transforms.thirdPersonLeftHand, transforms.thirdPersonRightHand, transforms.firstPersonLeftHand,
                transforms.firstPersonRightHand, transforms.head, transforms.gui, transforms.ground, transforms.fixed);
        return mix(h, Objects.hashCode(transforms.moddedTransforms));
    }

    private static long mix(long h, long value) {
        h ^= value + 0x9E3779B97F4A7C15L + (h << 6) + (h >>> 2);
        return h * 0xBF58476D1CE4E5B9L;
    }
}
