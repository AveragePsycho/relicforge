package com.jams.relicforge.core.plenum;

/**
 * A Main's pressure (design 3.2): 0 to 100, shared by everyone on the server. It rises on its own, about from empty to
 * full in three days, and falls as Plenum Taps draw Mana from it. A Tap's flow follows the pressure, so a Main settles
 * at the pressure where what all its Taps draw matches what it regrows: one Tap keeps it high, several split about the
 * same total between them. Pure.
 */
public final class Pressure {
    private Pressure() {}

    public static final double FULL = 100;
    /** Pressure regrown a tick: empty to full in three Minecraft days (72,000 ticks). */
    public static final double REGROW_PER_TICK = FULL / 72_000.0;
    /** A Tap's flow at full pressure, Mana a second (it's this times pressure / 100). */
    public static final double TAP_FLOW = 5;
    /** Pressure a Main loses for each Mana its Taps draw: one Tap holds it near 60 (3 Mana a second). */
    public static final double PER_MANA = REGROW_PER_TICK * 20 / 3.0;
    /** The gauge readout's steps (0 to 4). */
    public static final int BANDS = 5;

    /** What a Main nobody has drawn on yet starts at: 40 to 80, by its id. */
    public static double initial(long seed, long edgeId) {
        long h = Mains.mix(seed ^ 0x50524553L, edgeId, 7);
        return 40 + 40 * ((h >>> 11) * 0x1.0p-53);
    }

    /** {@code p} after {@code ticks} of regrowth. */
    public static double regrown(double p, long ticks) {
        return Math.min(FULL, p + REGROW_PER_TICK * Math.max(0, ticks));
    }

    /** A Tap's flow at pressure {@code p}, Mana a second. */
    public static double tapFlow(double p) {
        return TAP_FLOW * Math.max(0, Math.min(FULL, p)) / FULL;
    }

    /** {@code p} after Taps drew {@code mana} from it. */
    public static double drawn(double p, double mana) {
        return Math.max(0, p - PER_MANA * Math.max(0, mana));
    }

    /** The gauge's needle step for {@code p}: 0 (empty) to 4 (past 90, close to bursting). */
    public static int band(double p) {
        if (p >= 90) return 4;
        if (p >= 65) return 3;
        if (p >= 40) return 2;
        if (p >= 15) return 1;
        return 0;
    }
}
