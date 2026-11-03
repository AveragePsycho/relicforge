package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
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

    /** Polish P6: a heavy room door on a closer with a keycard lock, not a farmhouse's oak (tools/gen_level_doors.py). */
    public static final BlockSetType GUEST = BlockSetType.register(new BlockSetType("relicforge_guest", true,
            net.minecraft.world.level.block.SoundType.WOOD,
            SoundEvent.createVariableRangeEvent(RelicForge.id("door.hotel.close")),
            SoundEvent.createVariableRangeEvent(RelicForge.id("door.hotel.open")),
            SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundEvents.WOODEN_PRESSURE_PLATE_CLICK_OFF,
            SoundEvents.WOODEN_PRESSURE_PLATE_CLICK_ON, SoundEvents.WOODEN_BUTTON_CLICK_OFF, SoundEvents.WOODEN_BUTTON_CLICK_ON));

    public GuestDoorBlock(Properties properties) {
        super(properties, GUEST);
        registerDefaultState(defaultBlockState().setValue(NUMBER, 0).setValue(TAG, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NUMBER, TAG);
    }
}
