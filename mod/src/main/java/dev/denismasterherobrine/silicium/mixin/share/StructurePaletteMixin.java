package dev.denismasterherobrine.silicium.mixin.share;

import dev.denismasterherobrine.silicium.share.TemplateSharing;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StructureTemplate.Palette.class)
public abstract class StructurePaletteMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$share(List<StructureTemplate.StructureBlockInfo> blocks, CallbackInfo ci) {
        TemplateSharing.share(blocks);
    }
}
