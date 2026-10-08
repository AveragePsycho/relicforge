package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A bare bulb in a wire cage on a boiler-room wall (rf147), facing away from the wall. Flickers like a
 * fluorescent panel; you walk past it, not into it.
 */
public class CagedLampBlock extends FluorescentPanelBlock {
    public CagedLampBlock(Properties properties) {
        super(properties, 14);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction d = state.getValue(FACING);
        return BackroomsFixtureBlock.turn(d.getAxis().isHorizontal() ? d : Direction.NORTH, 5, 4, 9, 11, 12, 16);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
}
