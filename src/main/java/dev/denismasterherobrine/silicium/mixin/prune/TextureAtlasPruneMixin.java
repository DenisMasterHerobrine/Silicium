package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.PrunedAtlas;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
public abstract class TextureAtlasPruneMixin implements PrunedAtlas.Host {
    @Shadow
    private List<SpriteContents> sprites;

    @Shadow
    private List<TextureAtlasSprite.Ticker> animatedTextures;

    @Shadow
    private Map<ResourceLocation, TextureAtlasSprite> texturesByName;

    @Unique
    private volatile PrunedAtlas silicium$pruned;

    @Inject(method = "upload", at = @At("HEAD"))
    private void silicium$pruneUploadHead(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        PrunedAtlas old = this.silicium$pruned;
        PrunedAtlas state = PrunedAtlas.forPreparations(preparations);
        this.silicium$pruned = state;
        if (old != null && old != state) {
            old.retire();
        }
    }

    @Inject(method = "upload", at = @At("RETURN"))
    private void silicium$pruneUploadReturn(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        PrunedAtlas state = this.silicium$pruned;
        if (state != null) {
            state.goLive(this);
        }
    }

    @WrapOperation(method = "getSprite", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;getOrDefault(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object silicium$lateSprite(Map<?, ?> byName, Object name, Object missing, Operation<Object> original) {
        Object sprite = original.call(byName, name, missing);
        if (sprite == missing) {
            if (name == AssetPruning.PROBE) {
                AssetPruning.probed(0);
                return sprite;
            }
            PrunedAtlas state = this.silicium$pruned;
            if (state != null && missing != null && name instanceof ResourceLocation id) {
                TextureAtlasSprite late = state.lateSprite(id);
                if (late != null) {
                    return late;
                }
            }
        } else if (this.silicium$pruned != null && name instanceof ResourceLocation id) {
            AssetPruning.requested(id);
        }
        return sprite;
    }

    @Override
    public PrunedAtlas silicium$pruned() {
        return this.silicium$pruned;
    }

    @Override
    public void silicium$adopt(List<TextureAtlasSprite> restored) {
        TextureAtlas self = (TextureAtlas) (Object) this;
        Logger logger = LoggerFactory.getLogger("Silicium");
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        List<SpriteContents> contents = new ArrayList<>(this.sprites);
        List<TextureAtlasSprite.Ticker> tickers = new ArrayList<>(this.animatedTextures);
        Map<ResourceLocation, TextureAtlasSprite> byName = new HashMap<>(this.texturesByName);
        try {
            self.bind();
            for (TextureAtlasSprite sprite : restored) {
                try {
                    sprite.uploadFirstFrame();
                } catch (Throwable t) {
                    logger.warn("[Silicium] Asset pruning: could not upload restored texture {}", sprite.contents().name(), t);
                    continue;
                }
                contents.add(sprite.contents());
                TextureAtlasSprite.Ticker ticker = sprite.createTicker();
                if (ticker != null) {
                    tickers.add(ticker);
                }
                byName.put(sprite.contents().name(), sprite);
            }
        } finally {
            GlStateManager._bindTexture(bound);
        }
        this.sprites = List.copyOf(contents);
        this.animatedTextures = List.copyOf(tickers);
        this.texturesByName = Map.copyOf(byName);
    }
}
