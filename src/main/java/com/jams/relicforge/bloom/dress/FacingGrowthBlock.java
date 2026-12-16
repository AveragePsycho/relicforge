package com.jams.relicforge.bloom.dress;

import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A one-block growth turned any of four ways for variety (thread G v3: mould mounds, lantern caps), standing on the floor
 * or hung from a ceiling.
 */
public class FacingGrowthBlock extends GrowthBlock {
    private final Direction support;
    private final VoxelShape shape;
    private final boolean solid;

    public FacingGrowthBlock(Properties properties, Direction support, VoxelShape shape, boolean solid) {
        super(properties);
        this.support = support;
        this.shape = shape;
        this.solid = solid;
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(StackedGrowthBlock.FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(StackedGrowthBlock.FACING);
    }

    @Override
    protected Direction support(BlockState state) {
        return support;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shape;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return solid ? shape : Shapes.empty();
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState s, Rotation r) {
        return s.setValue(StackedGrowthBlock.FACING, r.rotate(s.getValue(StackedGrowthBlock.FACING)));
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState s, Mirror m) {
        return s.rotate(m.getRotation(s.getValue(StackedGrowthBlock.FACING)));
    }
}
