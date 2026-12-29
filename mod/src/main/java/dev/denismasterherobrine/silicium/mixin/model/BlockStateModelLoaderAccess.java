package dev.denismasterherobrine.silicium.mixin.model;

import java.util.Map;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BlockStateModelLoader.class)
public interface BlockStateModelLoaderAccess {
    @Invoker("loadBlockStateDefinitions")
    void silicium$loadBlockStateDefinitions(ResourceLocation id, StateDefinition<Block, BlockState> definition);

    @Accessor("STATIC_DEFINITIONS")
    static Map<ResourceLocation, StateDefinition<Block, BlockState>> silicium$staticDefinitions() {
        throw new AssertionError();
    }
}
