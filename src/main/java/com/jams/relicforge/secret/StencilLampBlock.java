package com.jams.relicforge.secret;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The carriers pass (rf653), a Fact's LIGHT clue: a small brass wall lamp with a pierced shade. Dark most of the day; at
 * its one hour it lights, and the holes in its shade throw the line onto the floor in front of it. Nothing else says so.
 */
public class StencilLampBlock extends ClueBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape N = Block.box(5, 3, 9, 11, 10, 16), S = Block.box(5, 3, 0, 11, 10, 7),
            W = Block.box(9, 3, 5, 16, 10, 11), E = Block.box(0, 3, 5, 7, 10, 11);

    public StencilLampBlock(Properties p) {
        super(p, Look.LAMP);
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(LIT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> S;
            case WEST -> W;
            case EAST -> E;
            default -> N;
        };
    }
}
