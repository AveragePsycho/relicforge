package com.jams.relicforge.workshop;

import com.jams.relicforge.core.workshop.Rig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Expandable stations: a Quench Trough's bath warms with every quench taken in it and cools back over a minute or so. A
 * longer trough holds more water, so each quench warms it less. Kept in memory only: a restart finds every bath cold.
 */
public final class Troughs {
    private Troughs() {}

    /** A quench at full heat in a one-block trough warms the bath this many steps; the bath cools back over about a minute. */
    static final double WARM_PER_QUENCH = 3, COOL_TICKS = 1200;

    private record Key(ResourceKey<Level> dim, long pos) {}

    private record Bath(double steps, long at) {}

    private static final Map<Key, Bath> BATHS = new HashMap<>();

    private static Key key(ServerLevel level, BlockPos pos) {
        return new Key(level.dimension(), pos.asLong());
    }

    private static double now(ServerLevel level, Key k) {
        Bath b = BATHS.get(k);
        if (b == null) return 0;
        double v = b.steps() * Math.exp(-(level.getGameTime() - b.at()) / COOL_TICKS);
        if (v < 0.05) {
            BATHS.remove(k);
            return 0;
        }
        return v;
    }

    /** How warm the trough at {@code pos} is now, 0 to 9 steps. */
    public static int warmth(ServerLevel level, BlockPos pos, Rig rig) {
        return (int) Math.max(0, Math.min(9, Math.floor(now(level, key(level, pos)))));
    }

    /** A quench from {@code heat} was just taken in the trough at {@code pos}. */
    public static void quenched(ServerLevel level, BlockPos pos, Rig rig, double heat) {
        Key k = key(level, pos);
        double add = WARM_PER_QUENCH * Math.max(0, Math.min(1, heat)) / Math.max(1, rig.size());
        BATHS.put(k, new Bath(Math.min(9, now(level, k) + add), level.getGameTime()));
        if (BATHS.size() > 512) BATHS.clear();
    }
}
