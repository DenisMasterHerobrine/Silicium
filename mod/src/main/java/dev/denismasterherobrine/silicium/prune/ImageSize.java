package dev.denismasterherobrine.silicium.prune;

import java.io.DataInputStream;
import java.io.IOException;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.server.packs.resources.Resource;

// The size of a sprite, read without decoding its image.
record ImageSize(int width, int height) {
    // The game could not load that texture either.
    static final ImageSize UNKNOWN = new ImageSize(0, 0);
    private static final int LARGEST = 16384;

    static ImageSize of(Resource resource) {
        try (DataInputStream data = new DataInputStream(resource.open())) {
            data.readLong();
            data.readLong();
            int width = data.readInt();
            int height = data.readInt();
            if (width <= 0 || height <= 0 || width > LARGEST || height > LARGEST) {
                return UNKNOWN;
            }
            //? if >=1.21.4 {
            /*AnimationMetadataSection animation = resource.metadata().getSection(AnimationMetadataSection.TYPE).orElse(null);
            *///?} else {
            AnimationMetadataSection animation = resource.metadata().getSection(AnimationMetadataSection.SERIALIZER).orElse(null);
            //?}
            FrameSize frame = animation != null ? animation.calculateFrameSize(width, height) : new FrameSize(width, height);
            return frame.width() > 0 && frame.height() > 0 && width % frame.width() == 0 && height % frame.height() == 0
                    ? new ImageSize(frame.width(), frame.height()) : UNKNOWN;
        } catch (IOException | RuntimeException e) {
            return UNKNOWN;
        }
    }

    // The highest mip level an atlas with this sprite can have.
    int mipLimit() {
        return this.width == 0 ? Integer.MAX_VALUE
                : Math.min(Integer.numberOfTrailingZeros(this.width), Integer.numberOfTrailingZeros(this.height));
    }
}
