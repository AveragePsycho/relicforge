package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A tether post (rf214; part 4 step 4) on a conduit: its tip spins up and hums ({@link #SPIN}), then it shoots a
 * filament that roots you for a few seconds. Strike the filament to cut free, or get out of its reach while it spins.
 */
public class BlightTetherBlock extends BlightLitBlock {
    public static final BooleanProperty SPIN = BooleanProperty.create("spin");
    private static final VoxelShape SHAPE = Block.box(4.5, 0, 4.5, 11.5, 15, 11.5);

    public BlightTetherBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SPIN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SPIN);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
