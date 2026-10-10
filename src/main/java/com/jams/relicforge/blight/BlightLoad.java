package com.jams.relicforge.blight;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

/**
 * How hard the Blight may work right now (rf212), after Sculk Horde's auto performance system: the server's average
 * tick time is watched, and after half a minute of strain the Blight drops a tier (its builders, veins, Tenders and
 * printing slow down; the work is the same, it just takes longer), coming back up a tier after three good minutes.
 *
 * <p>Tiers: 0 full, 1 strained (over 45 ms a tick), 2 heavy (over 60), 3 crawling (over 90).
 */
public final class BlightLoad {
    private BlightLoad() {}

    private static final double[] OVER = {45, 60, 90};
    private static final int DOWN_AFTER = 600, UP_AFTER = 3600;
    private static final float[] SCALE = {1f, 0.5f, 0.25f, 0.1f};

    private static int tier, overFor, underFor, forced = -1;

    /** The tier now (0 full to 3 crawling). */
    public static int tier() {
        return forced >= 0 ? forced : tier;
    }

    /** How much of its usual work the Blight does per tick now (1 at full). */
    public static float scale() {
        return SCALE[tier()];
    }

    /** At least one, a share of {@code n}. */
    public static int scaled(int n) {
        return Math.max(1, Math.round(n * scale()));
    }

    /** Debug: pins the tier (-1 lets it follow the load again). */
    public static void force(int t) {
        forced = t < 0 ? -1 : Math.min(3, t);
    }

    /** Every 20 ticks, from the overworld's tick. */
    static void watch(MinecraftServer server) {
        double ms = server.getAverageTickTime();
        int want = 0;
        while (want < OVER.length && ms > OVER[want]) want++;
        if (want > tier) {
            underFor = 0;
            overFor += 20;
            if (overFor >= DOWN_AFTER) {
                tier = Math.min(3, tier + 1);
                overFor = 0;
            }
        } else if (want < tier) {
            overFor = 0;
            underFor += 20;
            if (underFor >= UP_AFTER) {
                tier--;
                underFor = 0;
            }
        } else {
            overFor = underFor = 0;
        }
    }

    /** How far from a player a Hive keeps working (blocks); past it a Hive waits (its strain still grows with time). */
    public static final int AWAKE = 160;

    /** Whether any player (not a spectator) is within {@link #AWAKE} blocks of {@code pos}, across the level. */
    public static boolean watched(ServerLevel level, BlockPos pos) {
        for (var p : level.players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - pos.getX(), dz = p.getZ() - pos.getZ();
            if (dx * dx + dz * dz <= (double) AWAKE * AWAKE) return true;
        }
        return false;
    }

    public static String describe(MinecraftServer server) {
        return "Blight load: tier " + tier() + (forced >= 0 ? " (pinned)" : "") + " of 3, work x" + scale() + ", server "
                + Math.round(server.getAverageTickTime() * 10) / 10.0 + " ms a tick";
    }
}
