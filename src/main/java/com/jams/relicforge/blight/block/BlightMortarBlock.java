package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A mortar (rf214; part 4 step 4) at a gallery's tip: a squat barrel in a ring mount. It lobs crystal shards in an arc
 * that burst in a ring, a ring of light on the ground where each will land (Defences, BlightShard).
 */
public class BlightMortarBlock extends BlightLitBlock {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 13, 15);

    public BlightMortarBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
