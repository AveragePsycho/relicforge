package com.jams.relicforge.secret.lab;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A piece of the House's lab equipment (Jams 2026-11-02, the alien lab): decoration only, facing the way its front
 * looks. Its shape is given facing north, in model pixels, and turned for the other three ways.
 */
public class LabBlock extends HorizontalDirectionalBlock {
    private final VoxelShape[] shapes = new VoxelShape[4];

    /** {@code boxes}: groups of six (x0, y0, z0, x1, y1, z1), facing north. */
    public LabBlock(Properties p, double... boxes) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = Shapes.empty();
            for (int i = 0; i + 6 <= boxes.length; i += 6) s = Shapes.or(s, turned(d, boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]));
            shapes[d.get2DDataValue()] = s.isEmpty() ? Shapes.block() : s;
        }
    }

    /** A north-facing box turned to face {@code d} (as the blockstate turns the model: clockwise looking down). */
    static VoxelShape turned(Direction d, double x0, double y0, double z0, double x1, double y1, double z1) {
        double ax = x0, az = z0, bx = x1, bz = z1;
        switch (d) {
            case EAST -> { ax = 16 - z1; bx = 16 - z0; az = x0; bz = x1; }
            case SOUTH -> { ax = 16 - x1; bx = 16 - x0; az = 16 - z1; bz = 16 - z0; }
            case WEST -> { ax = z0; bx = z1; az = 16 - x1; bz = 16 - x0; }
            default -> {}
        }
        return Block.box(ax, y0, az, bx, y1, bz);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }
}
