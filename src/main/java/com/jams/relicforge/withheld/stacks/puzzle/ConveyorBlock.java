package com.jams.relicforge.withheld.stacks.puzzle;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;

/** A conveyor (V6's wing, the Plating Shop): it carries whatever stands on it the way it faces, through the presses. */
public class ConveyorBlock extends HorizontalDirectionalBlock {
    /** Blocks a tick it carries at. */
    static final double SPEED = 0.16;

    public ConveyorBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity e) {
        Direction d = state.getValue(FACING);
        Vec3 v = e.getDeltaMovement();
        // Carried along, held to the belt's middle across it.
        double across = d.getAxis() == Direction.Axis.X ? (pos.getZ() + 0.5 - e.getZ()) * 0.1 : (pos.getX() + 0.5 - e.getX()) * 0.1;
        double vx = d.getStepX() != 0 ? d.getStepX() * SPEED : v.x * 0.6 + across;
        double vz = d.getStepZ() != 0 ? d.getStepZ() * SPEED : v.z * 0.6 + across;
        e.setDeltaMovement(vx, v.y, vz);
        e.hurtMarked = true;
        super.stepOn(level, pos, state, e);
    }
}
