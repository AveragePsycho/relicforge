package com.jams.relicforge.archivist.godbox;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The Godbox's own record: whether the world has been given one, whether it has been used, and the rewind under way. */
public final class GodboxState extends SavedData {
    private static final String NAME = RelicForge.MODID + "_archivist_godbox";

    public boolean given, used, rewinding;
    /** Who opened it, and how many chunks of damage there were to put back. */
    public String usedBy = "";
    public int total;

    public static GodboxState of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(GodboxState::load, GodboxState::new, NAME);
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putBoolean("Given", given);
        t.putBoolean("Used", used);
        t.putBoolean("Rewinding", rewinding);
        t.putString("UsedBy", usedBy);
        t.putInt("Total", total);
        return t;
    }

    private static GodboxState load(CompoundTag t) {
        GodboxState s = new GodboxState();
        s.given = t.getBoolean("Given");
        s.used = t.getBoolean("Used");
        s.rewinding = t.getBoolean("Rewinding");
        s.usedBy = t.getString("UsedBy");
        s.total = t.getInt("Total");
        return s;
    }
}
