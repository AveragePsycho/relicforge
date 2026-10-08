package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A hotel guest room's door (rf165): panelled walnut, a brass number plate and a spyhole, a lever handle; unlike the
 * locked doors in the corridors it opens like any wooden door. {@link #NUMBER}: which room number its plate shows (the
 * numbers repeat); {@link #TAG}: a do-not-disturb card hung on the handle.
 */
public class GuestDoorBlock extends DoorBlock {
    public static final IntegerProperty NUMBER = IntegerProperty.create("number", 0, 3);
    public static final BooleanProperty TAG = BooleanProperty.create("tag");

    public GuestDoorBlock(Properties properties) {
        super(properties, BlockSetType.OAK);
        registerDefaultState(defaultBlockState().setValue(NUMBER, 0).setValue(TAG, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NUMBER, TAG);
    }
}
