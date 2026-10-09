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
 * Lattice (part 3): an open truss of chitin a Hegemon extrudes in its Crucible (columns, ramps, wall ribs, bridges,
 * cages), and the Crucible's half-built scaffolds. It can't be broken: what the Hegemon builds it takes down itself
 * (blight.Crucibles keeps the log). It comes in half blocks, so its ramps are walked rather than jumped.
 */
public class BlightLatticeBlock extends Block {
    public static final BooleanProperty HALF = BooleanProperty.create("half");
    private static final VoxelShape SLAB = Block.box(0, 0, 0, 16, 8, 16);

    public BlightLatticeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(HALF, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT, HALF);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HALF) ? SLAB : super.getShape(state, level, pos, ctx);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }
}
