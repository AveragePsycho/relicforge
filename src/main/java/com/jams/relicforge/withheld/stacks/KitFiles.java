package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.Facing;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads a room template from a structure file's tag (Vault dungeons step 4): its kind from the file's name
 * ({@code <kind>_<name>}), its size, and its sockets from its jigsaw blocks (named {@code relicforge:<shape>_WxH/<tag>},
 * facing out of the room). Only NBT, so tests read the shipped files the same way the game does.
 */
public final class KitFiles {
    private KitFiles() {}

    /** The room a structure file holds; throws IllegalArgumentException (with why) if it can't be one. */
    public static DungeonKit.Room room(CompoundTag tag, String id, String name) {
        int u = name.indexOf('_');
        DungeonKit.Kind kind;
        try {
            kind = DungeonKit.Kind.valueOf((u < 0 ? name : name.substring(0, u)).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("its name doesn't start with a kind of room: " + name);
        }
        ListTag size = tag.getList("size", Tag.TAG_INT);
        if (size.size() != 3) throw new IllegalArgumentException("no size");
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        List<DungeonKit.Socket> sockets = new ArrayList<>();
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            CompoundTag state = palette.getCompound(b.getInt("state"));
            if (!state.getString("Name").equals("minecraft:jigsaw")) continue;
            String orientation = state.getCompound("Properties").getString("orientation");
            Facing f = facing(orientation.contains("_") ? orientation.substring(0, orientation.indexOf('_')) : orientation);
            String full = b.getCompound("nbt").getString("name");
            String[] parts = full.substring(full.indexOf(':') + 1).split("/");
            if (f == null || parts.length != 2) continue;
            DungeonKit.Tag st;
            try {
                st = DungeonKit.Tag.valueOf(parts[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                continue;
            }
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            sockets.add(new DungeonKit.Socket(pos.getInt(0), pos.getInt(1), pos.getInt(2), f, parts[0], st));
        }
        return new DungeonKit.Room(id, kind, size.getInt(0), size.getInt(1), size.getInt(2), sockets, false);
    }

    static Facing facing(String name) {
        for (Facing f : Facing.values()) if (f.name().toLowerCase(Locale.ROOT).equals(name)) return f;
        return null;
    }
}
