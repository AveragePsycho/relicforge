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
 * A lens turret (rf214; part 4 step 4): a turning lens on a base, on the Ward's pylons and the Crown's prongs. It locks
 * on to a player the Hive has noticed, a thin aiming line brightening for a second, then fires a beam. Break its line
 * of sight, or break the lens. The base is the block's model; the head that turns is its block entity's renderer.
 */
public class BlightTurretBlock extends BlightLitBlock implements EntityBlock {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public BlightTurretBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlightTurretBlockEntity(pos, state);
    }
}
