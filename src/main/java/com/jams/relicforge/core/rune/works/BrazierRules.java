package com.jams.relicforge.core.rune.works;

/**
 * The Mana Brazier's numbers (Create integration, layer 2; C3 A one way). A Brazier fed off a Conduit network heats what
 * stands on it (a Create Basin or boiler tank): kindled, or seething for three times the Mana. It pays only while
 * something above it takes heat, and goes cold when its Mana runs out. All of these numbers are placeholders for
 * playtesting.
 */
public final class BrazierRules {
    private BrazierRules() {}

    /** Mana a second while kindled; seething costs {@link #SEETHING_TIMES} as much. */
    public static final double KINDLED_PER_SECOND = 0.5;
    public static final double SEETHING_TIMES = 3;
    /** Mana a Brazier holds, so a network's hiccup doesn't put it out at once. */
    public static final double CAP = 120;

    /** The heat a Brazier burns at: 0 cold, 1 kindled, 2 seething. */
    public static int heat(boolean fierce, boolean heating, double charge, double bill) {
        if (!heating || charge < bill || bill <= 0) return 0;
        return fierce ? 2 : 1;
    }

    /** Mana for {@code seconds} at the heat asked for. */
    public static double bill(boolean fierce, double seconds) {
        return KINDLED_PER_SECOND * (fierce ? SEETHING_TIMES : 1) * Math.max(0, seconds);
    }
}
