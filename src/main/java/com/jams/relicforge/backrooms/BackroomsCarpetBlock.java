package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The Backrooms' carpet: dry, damp (under a leak), or soaked black at a leak's heart. Soaked carpet (rf278) drags at
 * whatever walks on it, a squelch like soul sand's: the Lobby's soaked patches, and the Custodian's "damp" floor.
 */
public class BackroomsCarpetBlock extends Block {
    public static final IntegerProperty DAMP = IntegerProperty.create("damp", 0, 2);
    /** The wettest carpet, which slows what stands on it. */
    public static final int SOAKED = 2;
    /** What soaked carpet leaves of a walker's sideways speed each step (soul sand keeps 0.4 of the walk). */
    public static final double SOAKED_DRAG = 0.7;

    public BackroomsCarpetBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(DAMP, 0));
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        // Runs where the walker's movement does (a player's on their client), so the drag is felt, not rubber-banded.
        if (state.getValue(DAMP) >= SOAKED && !entity.isSpectator()) {
            entity.setDeltaMovement(entity.getDeltaMovement().multiply(SOAKED_DRAG, 1, SOAKED_DRAG));
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DAMP);
    }
}
