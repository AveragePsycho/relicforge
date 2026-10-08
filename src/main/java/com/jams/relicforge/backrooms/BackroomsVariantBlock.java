package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A plain block of one of the deeper levels that comes in a few looks (rf147): bare concrete and its
 * stains, a parkade deck's paint and oil, a pillar's hazard stripes and bay signs, brick, tile. Which
 * looks a block has is up to its blockstate; {@link #VARIANT} just carries the layout's number.
 */
public class BackroomsVariantBlock extends Block {
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 9);

    public BackroomsVariantBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VARIANT);
    }
}
