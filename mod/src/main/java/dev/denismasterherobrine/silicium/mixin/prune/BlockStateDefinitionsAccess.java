package dev.denismasterherobrine.silicium.mixin.prune;

import java.util.Map;
//? if >=1.21.11 {
/*import net.minecraft.client.resources.model.BlockStateDefinitions;
*///?} else {
import net.minecraft.client.resources.model.BlockStateModelLoader;
//?}
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

//? if >=1.21.11 {
/*@Mixin(BlockStateDefinitions.class)
*///?} else {
@Mixin(BlockStateModelLoader.class)
//?}
public interface BlockStateDefinitionsAccess {
    @Accessor("STATIC_DEFINITIONS")
    static Map<ResourceLocation, StateDefinition<Block, BlockState>> silicium$pruneStaticDefinitions() {
        throw new AssertionError();
    }
}
