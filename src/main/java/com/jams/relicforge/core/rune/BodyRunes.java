package com.jams.relicforge.core.rune;

import java.util.List;

/**
 * Worn and flesh arrays (armour and flesh awling): the rules that differ from an array cut in a block.
 *
 * <p>A <b>worn array</b> is carved into a piece of armour (an awl in hand, the piece in the off hand). It
 * fires from its wearer, on what happens to them, and draws on the charge poured into the piece.
 *
 * <p>A <b>flesh array</b> is carved into a living body, the carver's own or a creature's, with an awl of
 * the {@link #FLESH_FAMILY} family. It runs on blood: carving hurts, every rune held costs the body
 * {@link #TAX_PER_RUNE} of its most health, and each firing costs health ({@link #bloodCost}) instead of
 * charge, never taking the body under {@link #MIN_HEALTH}. It hits {@link #FLESH_POWER}x as hard and rests
 * for {@link #FLESH_REST} of the time, and it dies with the body.
 */
public final class BodyRunes {
    private BodyRunes() {}

    /** Runes per array, by awl rank. */
    public static final int[] ARMOUR_RUNES = {4, 5, 6, 8, 10}, FLESH_RUNES = {3, 4, 5, 6, 8};
    /** The awl family that cuts flesh. */
    public static final String FLESH_FAMILY = "sanguine";
    public static final double FLESH_POWER = 1.3, FLESH_REST = 0.7;
    /** Health a firing costs per point of charge it would have cost. */
    public static final double BLOOD_PER_CHARGE = 0.08;
    /** Most health lost per rune held in the flesh; health lost per rune cut. */
    public static final double TAX_PER_RUNE = 1, CUT_PER_RUNE = 1;
    /** A flesh array never takes its body below this. */
    public static final double MIN_HEALTH = 2;
    /** How far a worn or flesh array reaches around its bearer, when its trigger doesn't say. */
    public static final double REACH = 8;

    /** Triggers about the bearer: only a body (or a flask's seal) has one. */
    public static final List<String> BEARER_WHEN = List.of("wounded", "cast", "burning", "hit");
    /** Triggers about a block, which a body hasn't got. */
    public static final List<String> BLOCK_WHEN = List.of("tripwire", "pressure", "signal", "powered", "stocked", "ripe", "measure");
    /** Actions on the bearer themselves. */
    public static final List<String> BEARER_WHAT = List.of("mend", "harden", "surge");
    /** Machine actions, which need a block. */
    public static final List<String> BLOCK_WHAT = List.of("signal", "pulse_out", "latch", "shove", "ferry", "harvest", "sow", "craft", "kindle",
            "crush", "wash", "sift", "kiln", "cistern", "anchor", "mill", "press", "mould", "chill", "still", "cauldron", "intake", "outflow",
            "channel", "conduit", "trough", "sustain");

    /** Whether {@code awl} can carve into flesh at all. */
    public static boolean cutsFlesh(Awl awl) {
        return awl.families().contains(FLESH_FAMILY);
    }

    /** Health one firing of a flesh array costs. */
    public static double bloodCost(Program p) {
        return Math.round(p.cost() * BLOOD_PER_CHARGE * 10) / 10.0;
    }

    /** Whether a body at {@code health} can pay {@code cost} without going under {@link #MIN_HEALTH}. */
    public static boolean canBleed(double health, double cost) {
        return health - cost >= MIN_HEALTH - 1e-9;
    }

    /** Most health lost while {@code runes} runes are carved in the flesh. */
    public static double tax(int runes) {
        return Math.max(0, runes) * TAX_PER_RUNE;
    }

    /**
     * Whether a body whose most health (before the tax) is {@code maxHealth} can take {@code runes} runes in
     * all: the tax must leave it at least {@link #MIN_HEALTH} past {@link #MIN_HEALTH}.
     */
    public static boolean roomFor(double maxHealth, int runes) {
        return maxHealth - tax(runes) >= MIN_HEALTH * 2 - 1e-9;
    }
}
