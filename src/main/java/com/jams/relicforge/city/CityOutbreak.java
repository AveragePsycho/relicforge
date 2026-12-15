package com.jams.relicforge.city;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Locale;

/**
 * The season flag for the Bloom, the city outbreak (zombie outbreak brief C, "season gate"; question 8 A). The outbreak is not let
 * out of the Research Floor: the superstructure copied it into the dish with the season's cities. So it is active for
 * any season that began with city biomes in the world ({@link CityBiomes#exist}: a season turn, or a new world), until
 * its pinnacle fight is won and it goes {@link #quiet}. While it is active the Research Floor lets nothing out
 * ({@code secret.Containment.release} refuses every cell, and the Hive cell stops failing by itself).
 *
 * <p>A world already part-way through a season when Ground Zero (or this code) arrives is not armed: its Research Floor
 * keeps working as before until the next season turn, or until an admin forces it with {@code /relicforge city outbreak
 * on|off|auto}. A season turn puts the mode back to auto and wakes it again ({@link #seasonReset}).
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CityOutbreak extends SavedData {
    static final String NAME = RelicForge.MODID + "_city_outbreak";

    /** How the flag is decided: by the world's biomes, or forced by an admin. */
    public enum Mode {
        AUTO, ON, OFF;

        public final String id = name().toLowerCase(Locale.ROOT);
    }

    Mode mode = Mode.AUTO;
    /** This season began with cities in the world (auto mode's answer). */
    boolean armed;
    /** Whether this world has been looked at once (a new world arms itself, a live one waits for its next season). */
    boolean decided;
    /** The pinnacle fight was won this season: the cities are quiet and the Research Floor's cells may open again. */
    boolean quiet;

    public static CityOutbreak of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CityOutbreak::load, CityOutbreak::new, NAME);
    }

    /** Whether the city outbreak is active now. Null server (client, tests without one): no. */
    public static boolean active(MinecraftServer server) {
        return server != null && present(server) && !of(server).quiet;
    }

    /**
     * Whether the Bloom holds the cities this season at all, quieted or not (H4 A, 2026-12-15: a cured city keeps its
     * sleepers, wanderers and loot, only the hordes stop). Spawn takeover follows this, not {@link #active}.
     */
    public static boolean present(MinecraftServer server) {
        if (server == null) return false;
        CityOutbreak d = of(server);
        return switch (d.mode) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> d.armed && CityBiomes.exist(server);
        };
    }

    /** Whether the Research Floor is held shut by the city outbreak (the gate Containment asks). */
    public static boolean holdsFloor(MinecraftServer server) {
        return active(server);
    }

    public Mode mode() {
        return mode;
    }

    public boolean armed() {
        return armed;
    }

    public boolean quieted() {
        return quiet;
    }

    public static void setMode(MinecraftServer server, Mode mode) {
        CityOutbreak d = of(server);
        d.mode = mode;
        d.setDirty();
    }

    /**
     * The pinnacle fight was won (thread F calls this): quiet for the rest of the season. The cells free again, counts
     * stop regrowing and hordes stop forming (thread B reads {@link #active}), but the cities stay the Bloom's.
     */
    public static void quiet(MinecraftServer server, boolean quiet) {
        CityOutbreak d = of(server);
        d.quiet = quiet;
        d.setDirty();
    }

    /** Season turn: back to auto and awake (the new season's cities carry it again). */
    public static void seasonReset(MinecraftServer server) {
        CityOutbreak d = of(server);
        d.mode = Mode.AUTO;
        d.quiet = false;
        d.armed = CityBiomes.exist(server);
        d.decided = true;
        d.setDirty();
    }

    /** A new world (under five minutes old the first time this runs) starts its first season with its cities. */
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        CityOutbreak d = of(server);
        if (d.decided) return;
        d.decided = true;
        d.armed = server.overworld().getGameTime() < NEW_WORLD && CityBiomes.exist(server);
        d.setDirty();
    }

    /** Game ticks under which a world counts as new. */
    static final long NEW_WORLD = 6000;

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putString("Mode", mode.id);
        tag.putBoolean("Quiet", quiet);
        tag.putBoolean("Armed", armed);
        tag.putBoolean("Decided", decided);
        return tag;
    }

    static CityOutbreak load(CompoundTag tag) {
        CityOutbreak d = new CityOutbreak();
        for (Mode m : Mode.values()) if (m.id.equals(tag.getString("Mode"))) d.mode = m;
        d.quiet = tag.getBoolean("Quiet");
        d.armed = tag.getBoolean("Armed");
        d.decided = tag.getBoolean("Decided");
        return d;
    }
}
