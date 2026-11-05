package com.jams.relicforge.core.withheld;

/**
 * The Ablative suite's numbers (Withheld Index S6, behind the Decommissioned Line): plates bolted onto the bearer, each
 * taking most of one hit as it breaks and flying back at whoever struck; shed all at once as a volley. Plating takes
 * stock, stripped from armoured kills (and a slow trickle). Pure.
 */
public final class AblativeRules {
    private AblativeRules() {}

    /** Plates worn at once by tier (Rare, Fabled, Mythic), one more standing alone. */
    public static int plates(int tierFromRare, boolean alone) {
        int[] by = {2, 6, 6};
        return by[Math.max(0, Math.min(2, tierFromRare))] + (alone ? 1 : 0);
    }

    /** Stock held at most: two plates' worth per socket. */
    public static int stockCap(int plates) {
        return Math.max(2, plates * 2);
    }

    /** The share of a hit a breaking plate takes. */
    public static final double ABSORB = 0.7;
    /** Armour a plate adds while it's on. */
    public static final double ARMOUR = 1.5;
    /** Ticks between stock trickling in on its own. */
    public static final int TRICKLE = 900;
    /** Full Plating (Mythic): how long the fortress holds before every plate goes. */
    public static final int FULL_TICKS = 200;
    /** A shed volley's reach. */
    public static final double VOLLEY = 12;
    /** riveted: how near a block behind it must be. */
    public static final double PIN = 2;
    /** stripped: armour off a stack, and stacks at most. */
    public static final double STRIP = 2;
    public static final int STRIP_MAX = 5;

    /** The hit a plate lets through. */
    public static double through(double amount) {
        return amount * (1 - ABSORB);
    }

    /** Stock gained for a kill of something wearing {@code armour} points (or a Construct): one, two for heavy armour. */
    public static int stripped(double armour, boolean construct) {
        if (construct) return 2;
        return armour >= 10 ? 2 : armour > 0 ? 1 : 0;
    }
}
