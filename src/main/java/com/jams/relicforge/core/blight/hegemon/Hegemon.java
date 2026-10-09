package com.jams.relicforge.core.blight.hegemon;

/**
 * The Hegemon's numbers (part 3, section 10): S is its strain, at least 100. Past the caps strain only adds health,
 * damage and fractal depth, so the fight stays readable.
 */
public final class Hegemon {
    private Hegemon() {}

    public static final int MIN_STRAIN = 100;

    static int s(int strain) {
        return Math.max(MIN_STRAIN, strain);
    }

    /** Its span in blocks: 20, one more every 5 strain past 100, up to 48. */
    public static double span(int strain) {
        return Math.min(48, 20 + (s(strain) - 100) / 5.0);
    }

    /** Grammar depth: 2 + S/60, up to 5. */
    public static int depth(int strain) {
        return Math.min(5, 2 + s(strain) / 60);
    }

    /** Most cores: 1 + S/80, up to 6. */
    public static int cores(int strain) {
        return Math.min(6, 1 + s(strain) / 80);
    }

    /** Most hitbox parts: 12 + S/10, up to 32. */
    public static int hitboxes(int strain) {
        return Math.min(32, 12 + s(strain) / 10);
    }

    /** Most parts in a genome, and blocks of span it may never exceed. */
    public static final int MAX_PARTS = 120;

    /** The bar: 3000 x (1 + S/40) x (1 + 0.5 per player past the first). */
    public static double health(int strain, int players) {
        return 3000 * (1 + s(strain) / 40.0) * (1 + 0.5 * Math.max(0, players - 1));
    }

    public static double armour(int strain) {
        return 12 + s(strain) / 15.0;
    }

    /** Ticks of warning before a move lands: 24, one fewer every 25 strain past 100, never under 14. */
    public static int tell(int strain) {
        return Math.max(14, 24 - (s(strain) - 100) / 25);
    }

    public static final int TELL_FLOOR = 14;

    /** Moves threatening at once: 2, 3 in phase 3, one more with 3+ players, never over 4. */
    public static int threats(int phase, int players) {
        return Math.min(4, (phase >= 3 ? 3 : 2) + (players >= 3 ? 1 : 0));
    }

    /** Set pieces: 2 + S/150, up to 4. */
    public static int setPieces(int strain) {
        return Math.min(4, 2 + s(strain) / 150);
    }

    /** How low a core must come for someone on the floor to reach it (its underside, blocks over the floor). */
    public static final double REACH = 4.6;
}
