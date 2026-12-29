package dev.denismasterherobrine.silicium.mixin.prune;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.denismasterherobrine.silicium.client.Game;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.PrunedAtlas;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <1.21.11 {
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
//?}

@Mixin(TextureAtlas.class)
public abstract class TextureAtlasPruneMixin implements PrunedAtlas.Host {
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
        this.silicium$forgetRestored();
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

    @Unique
    private void silicium$name(List<TextureAtlasSprite> restored) {
        Map<ResourceLocation, TextureAtlasSprite> byName = new HashMap<>(this.texturesByName);
        restored.forEach(sprite -> byName.put(sprite.contents().name(), sprite));
        this.texturesByName = Map.copyOf(byName);
    }

    //? if >=1.21.11 {
    /*@Shadow
    private List<TextureAtlasSprite> sprites;

    @Shadow
    private List<SpriteContents.AnimationState> animatedTexturesStates;

    @Shadow
    private int width;

    @Shadow
    private int height;

    @Shadow
    private int maxMipLevel;

    @Shadow
    private int mipLevelCount;

    @Unique
    private final List<AutoCloseable> silicium$restoredBuffers = new ArrayList<>();

    @Shadow
    private void uploadInitialContents() {
        throw new AssertionError();
    }

    @Shadow
    private void uploadAnimationFrames() {
        throw new AssertionError();
    }

    // The game's own upload, given only the new sprites. It ends by drawing the animations.
    @Override
    public void silicium$adopt(List<TextureAtlasSprite> restored) {
        List<TextureAtlasSprite> allSprites = new ArrayList<>(this.sprites);
        List<SpriteContents.AnimationState> allStates = new ArrayList<>(this.animatedTexturesStates);
        List<TextureAtlasSprite> still = restored.stream().filter(sprite -> !sprite.contents().isAnimated()).toList();
        allSprites.addAll(restored);
        try {
            this.animatedTexturesStates = this.silicium$animate(restored.stream().filter(sprite -> sprite.contents().isAnimated()).toList());
            allStates.addAll(this.animatedTexturesStates);
            this.sprites = still;
            if (still.isEmpty()) {
                this.uploadAnimationFrames();
            } else {
                this.uploadInitialContents();
            }
        } catch (Throwable t) {
            LoggerFactory.getLogger("Silicium").warn("[Silicium] Asset pruning: could not upload {} restored textures", restored.size(), t);
        } finally {
            this.sprites = allSprites;
            this.animatedTexturesStates = allStates;
        }
        this.silicium$name(restored);
    }

    @Unique
    private List<SpriteContents.AnimationState> silicium$animate(List<TextureAtlasSprite> moving) {
        if (moving.isEmpty()) {
            return List.of();
        }
        var device = RenderSystem.getDevice();
        int size = Mth.roundToward(SpriteContents.UBO_SIZE, Game.uniformAlignment());
        int block = size * this.mipLevelCount;
        List<SpriteContents.AnimationState> states = new ArrayList<>();
        ByteBuffer data = MemoryUtil.memAlloc(moving.size() * block);
        try {
            for (int i = 0; i < moving.size(); i++) {
                moving.get(i).uploadSpriteUbo(data, i * block, this.maxMipLevel, this.width, this.height, size);
            }
            var buffer = device.createBuffer(() -> "Silicium restored sprites", 128, data);
            this.silicium$restoredBuffers.add(buffer);
            for (int i = 0; i < moving.size(); i++) {
                SpriteContents.AnimationState state = moving.get(i).createAnimationState(buffer.slice((long) i * block, block), size);
                if (state != null) {
                    states.add(state);
                }
            }
        } finally {
            MemoryUtil.memFree(data);
        }
        return states;
    }

    @Unique
    private void silicium$forgetRestored() {
        for (AutoCloseable buffer : this.silicium$restoredBuffers) {
            try {
                buffer.close();
            } catch (Exception e) {
                LoggerFactory.getLogger("Silicium").debug("[Silicium] Asset pruning: could not close a buffer of restored sprites", e);
            }
        }
        this.silicium$restoredBuffers.clear();
    }
    *///?} else {
    @Shadow
    private List<SpriteContents> sprites;

    @Shadow
    private List<TextureAtlasSprite.Ticker> animatedTextures;

    @Override
    public void silicium$adopt(List<TextureAtlasSprite> restored) {
        TextureAtlas self = (TextureAtlas) (Object) this;
        Logger logger = LoggerFactory.getLogger("Silicium");
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        List<SpriteContents> contents = new ArrayList<>(this.sprites);
        List<TextureAtlasSprite.Ticker> tickers = new ArrayList<>(this.animatedTextures);
        List<TextureAtlasSprite> uploaded = new ArrayList<>(restored.size());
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
                uploaded.add(sprite);
            }
        } finally {
            GlStateManager._bindTexture(bound);
        }
        this.sprites = List.copyOf(contents);
        this.animatedTextures = List.copyOf(tickers);
        this.silicium$name(uploaded);
    }

    @Unique
    private void silicium$forgetRestored() {
    }
    //?}
}
