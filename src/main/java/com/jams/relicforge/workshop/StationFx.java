package com.jams.relicforge.workshop;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.StationMove;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Audit 2026-10-25 finding 11: the forge's, the lab's and the grand works' moments in the world, as one STATION
 * PowerCue each (client.vfx.StationVfx draws it with Lodestone) rather than vanilla particles. Sounds stay with callers.
 */
public final class StationFx {
    private StationFx() {}

    /** The colour for a work of this rank (null: the forge's own gold). */
    public static int colour(Rarity rank) {
        return rank == null ? 0xFFE7A0 : com.jams.relicforge.juice.JuiceItems.color(rank);
    }

    public static void play(ServerLevel level, StationMove move, int rgb, Vec3 a, Vec3 b, float radius) {
        Visuals.tinted(level, rgb, PowerCue.STATION, a, b, radius, move.ordinal());
    }

    public static void play(ServerLevel level, StationMove move, int rgb, Vec3 at) {
        play(level, move, rgb, at, at, 1);
    }
}
