package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** The Backrooms' carpet: dry, damp (under a leak), or soaked black at a leak's heart. */
public class BackroomsCarpetBlock extends Block {
    public static final IntegerProperty DAMP = IntegerProperty.create("damp", 0, 2);

    public BackroomsCarpetBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(DAMP, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DAMP);
    }
}
