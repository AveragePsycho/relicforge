package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A rotor (rf205): an axle on any axis with a toothed ring round it that actually turns (its block entity's renderer
 * draws the ring). Used sparingly, a few to a Work; neighbours on a line turn opposite ways, like gears.
 */
public class BlightRotorBlock extends BlightPillarBlock implements EntityBlock {
    private static final VoxelShape Y = Block.box(1, 0, 1, 15, 16, 15);
    private static final VoxelShape X = Block.box(0, 1, 1, 16, 15, 15);
    private static final VoxelShape Z = Block.box(1, 1, 0, 15, 15, 16);

    public BlightRotorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlightRotorBlockEntity(pos, state);
    }
}
