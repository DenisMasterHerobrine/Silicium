package dev.denismasterherobrine.silicium.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

// The Mixin extensions of this version. Must not reference game classes.
final class Extensions {
    record Entry(Feature feature, Class<? extends SiliciumExtension> type, Supplier<SiliciumExtension> create, String missing) {
    }

    private static final String NOT_INSTALLED = "the Mixin extension could not be installed";

    private Extensions() {
    }

    static List<Entry> all() {
        List<Entry> all = new ArrayList<>();
        // Without these two the features still work, more carefully: see SiliciumBootstrap.
        add(all, Feature.SPRITE_COMPRESSION, dev.denismasterherobrine.silicium.texture.PixelAccessExtension.class, dev.denismasterherobrine.silicium.texture.PixelAccessExtension::new, null);
        add(all, Feature.LAZY_MIXIN_FIELDS, dev.denismasterherobrine.silicium.lazy.LazyFieldExtension.class, dev.denismasterherobrine.silicium.lazy.LazyFieldExtension::new, NOT_INSTALLED);
        //? if bakery {
        add(all, Feature.MODEL_BAKERY_TRIM, dev.denismasterherobrine.silicium.model.BakeryAccessExtension.class, dev.denismasterherobrine.silicium.model.BakeryAccessExtension::new, null);
        //?}
        //? if quads {
        add(all, Feature.BAKED_QUAD_DEDUP, dev.denismasterherobrine.silicium.quad.QuadStateCheckExtension.class, dev.denismasterherobrine.silicium.quad.QuadStateCheckExtension::new,
                "the BakedQuad field check could not be installed");
        add(all, Feature.QUAD_COMPRESSION, dev.denismasterherobrine.silicium.vertex.VertexAccessExtension.class, dev.denismasterherobrine.silicium.vertex.VertexAccessExtension::new,
                "the vertex read redirection could not be installed");
        //?}
        //? if >=1.21.1 {
        add(all, Feature.KUBEJS_COMPAT, dev.denismasterherobrine.silicium.compat.kubejs.KubeJsServerExtension.class, dev.denismasterherobrine.silicium.compat.kubejs.KubeJsServerExtension::new, NOT_INSTALLED);
        //?}
        //? if compat {
        add(all, Feature.OWO_COMPAT, dev.denismasterherobrine.silicium.compat.owo.OwoStackExtension.class, dev.denismasterherobrine.silicium.compat.owo.OwoStackExtension::new, NOT_INSTALLED);
        add(all, Feature.TACZ_COMPAT, dev.denismasterherobrine.silicium.compat.tacz.TaczSoundExtension.class, dev.denismasterherobrine.silicium.compat.tacz.TaczSoundExtension::new, NOT_INSTALLED);
        add(all, Feature.GECKOLIB_COMPAT, dev.denismasterherobrine.silicium.compat.geckolib.GeckoKeyframeExtension.class, dev.denismasterherobrine.silicium.compat.geckolib.GeckoKeyframeExtension::new, NOT_INSTALLED);
        add(all, Feature.AZURELIB_COMPAT, dev.denismasterherobrine.silicium.compat.azurelib.AzureKeyframeExtension.class, dev.denismasterherobrine.silicium.compat.azurelib.AzureKeyframeExtension::new, NOT_INSTALLED);
        //?}
        return all;
    }

    private static void add(List<Entry> all, Feature feature, Class<? extends SiliciumExtension> type, Supplier<SiliciumExtension> create, String missing) {
        all.add(new Entry(feature, type, create, missing));
    }
}
