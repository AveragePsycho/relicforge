package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A lens (rf205): a crystal of the Hive's light in a chitin cradle; what the Masts and Wards focus their beams through.
 * {@link #HANGING} (rf212) turns it over, its cradle up against the beam it hangs from.
 */
public class BlightLensBlock extends BlightLitBlock {
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 15.5, 14);
    private static final VoxelShape HUNG = Block.box(2, 0.5, 2, 14, 16, 14);

    public BlightLensBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HANGING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HANGING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState s = super.getStateForPlacement(context);
        if (s == null) s = defaultBlockState();
        return s.setValue(HANGING, context.getClickedFace() == Direction.DOWN);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HANGING) ? HUNG : SHAPE;
    }
}
