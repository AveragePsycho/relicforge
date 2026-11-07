package com.jams.relicforge.block.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: a forge part that holds items (Shelf, Casting Table): drops them when it's broken. */
public abstract class HeldItemsBlock extends ForgePartBlock implements EntityBlock {
    protected HeldItemsBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof HeldItemsBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, newState, moved);
    }
}
