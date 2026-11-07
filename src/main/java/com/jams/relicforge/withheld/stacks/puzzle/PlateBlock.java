package com.jams.relicforge.withheld.stacks.puzzle;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A thin plate hung on a wall, facing out (Vault dungeons step 6): sign-off sheets, cell plates, valves' wheels. */
public abstract class PlateBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape N = Block.box(2, 2, 14, 14, 14, 16), S = Block.box(2, 2, 0, 14, 14, 2),
            E = Block.box(0, 2, 2, 2, 14, 14), W = Block.box(14, 2, 2, 16, 14, 14);

    protected PlateBlock(Properties p) {
        super(p);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction d = ctx.getClickedFace().getAxis().isHorizontal() ? ctx.getClickedFace() : ctx.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, d);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> S;
            case EAST -> E;
            case WEST -> W;
            default -> N;
        };
    }
}
