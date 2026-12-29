package dev.denismasterherobrine.silicium.mixin.structure;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import dev.denismasterherobrine.silicium.structure.StructureUpgradeCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Structure files are upgraded by the template sources since 26.1.
//? if >=26.1 {
/*@Mixin(net.minecraft.world.level.levelgen.structure.templatesystem.loader.TemplateSource.class)
*///?} else {
@Mixin(StructureTemplateManager.class)
//?}
public abstract class StructureTemplateManagerMixin {
    @WrapOperation(method = "readStructure(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/datafix/DataFixTypes;updateToCurrentVersion(Lcom/mojang/datafixers/DataFixer;Lnet/minecraft/nbt/CompoundTag;I)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag silicium$cachedUpgrade(DataFixTypes type, DataFixer fixer, CompoundTag tag, int version, Operation<CompoundTag> original) {
        return StructureUpgradeCache.upgrade(tag, version, () -> original.call(type, fixer, tag, version));
    }
}
