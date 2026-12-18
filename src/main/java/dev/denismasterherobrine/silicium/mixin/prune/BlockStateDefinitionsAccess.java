package dev.denismasterherobrine.silicium.mixin.prune;

import java.util.Map;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockStateModelLoader.class)
public interface BlockStateDefinitionsAccess {
    @Accessor("STATIC_DEFINITIONS")
    static Map<ResourceLocation, StateDefinition<Block, BlockState>> silicium$pruneStaticDefinitions() {
        throw new AssertionError();
    }
}
