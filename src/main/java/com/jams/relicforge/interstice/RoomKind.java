package com.jams.relicforge.interstice;

import com.jams.relicforge.core.interstice.Room;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** core.interstice.Room as a blockstate value (same order, same names). */
public enum RoomKind implements StringRepresentable {
    OVERWORLD, PLENUM, LOBBY, PARKADE, BOILER_ROOMS, POOL_ROOMS, MALL, HOTEL, SCHOOL, LIBRARY, ABYSS, ANNEX;

    public static final EnumProperty<RoomKind> PROPERTY = EnumProperty.create("room", RoomKind.class);

    public Room room() {
        return Room.values()[ordinal()];
    }

    public static RoomKind of(Room room) {
        return values()[room.ordinal()];
    }

    @Override
    public String getSerializedName() {
        return room().id();
    }
}
