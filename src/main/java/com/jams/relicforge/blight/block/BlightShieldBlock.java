package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A shield membrane (rf214; part 4 step 4): the Ward's wall, standing between two pylons while both cores stand.
 * It can't be broken and stops creatures and shots; the Blight's own pass through it. Break a pylon and the wall
 * either side of it falls; it regrows when the pylon does.
 */
public class BlightShieldBlock extends Block {
    public BlightShieldBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext ec && passes(ec.getEntity())) return Shapes.empty();
        return Shapes.block();
    }

    /** The Hive's own walk through its wall (its creatures, Tenders, constructs and sentries). */
    static boolean passes(Entity e) {
        if (e == null || e.level().isClientSide) return false;
        return e instanceof com.jams.relicforge.entity.BlightTender || e instanceof com.jams.relicforge.entity.BlightConstruct
                || e instanceof com.jams.relicforge.entity.BlightSentry
                || (e instanceof net.minecraft.world.entity.Mob m && com.jams.relicforge.blight.Blight.get(m) != null);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean skipRendering(BlockState state, BlockState other, Direction side) {
        return other.is(this) || super.skipRendering(state, other, side);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }
}
