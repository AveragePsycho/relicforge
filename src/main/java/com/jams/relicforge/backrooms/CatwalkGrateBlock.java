package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A steel grating catwalk round a boiler hall (rf150): a plate at the top of its block you see down through. */
public class CatwalkGrateBlock extends Block {
    private static final VoxelShape PLATE = Block.box(0, 13, 0, 16, 16, 16);

    public CatwalkGrateBlock(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLATE;
    }
}
