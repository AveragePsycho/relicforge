package com.jams.relicforge.core.fight;

/**
 * Nether/End step 8 (design 4b.1): what the Dragon and the Wither give each player who struck them. A relic roll and
 * an artifact roll each, halved for every fight the same player has already been paid for (the research novelty rule:
 * the first few pay, a farm doesn't), and none at all from a fight that never happened (a caged Wither, a Dragon
 * that was never let near anyone). Materials always drop.
 */
public final class BossSpoils {
    private BossSpoils() {}

    /** A boss that never got this far from where it was first struck was held still (a cage): blocks, level ground. */
    public static final double MOVED = 16;
    /** A fight it never once hurt anyone in still counts after this long (seconds): a careful Crew isn't cheating. */
    public static final double LONG_ENOUGH = 60;
    /** Rolls are at least Rare; the Fabled chance at level 0 and the most it rises by at the top of the scaling. */
    public static final double FABLED_BASE = 0.15, FABLED_TOP = 0.35;
    /** The Fabled chance added for each pressure band a Wither was stoked with in an Incinerator. */
    public static final double STOKED_FABLED = 0.05;
    /** The level at which the Fabled chance is at its top. */
    public static final int TOP_LEVEL = 60;

    /** Whether a fight was a real one: it moved, and it reached someone (or it went on long enough). */
    public static boolean real(double moved, boolean reached, double seconds) {
        return moved >= MOVED && (reached || seconds >= LONG_ENOUGH);
    }

    /** The chance of each roll for a player already paid for {@code repeats} fights against this boss. */
    public static double chance(int repeats) {
        return Math.pow(0.5, Math.max(0, repeats));
    }

    /** How likely a roll is to be Fabled, by the boss's level. */
    public static double fabled(int level) {
        return FABLED_BASE + FABLED_TOP * Math.min(1, Math.max(0, level) / (double) TOP_LEVEL);
    }

    /** Whether a material drop (one per striker) is taken this fight: halved per repeat like the rest, the first always. */
    public static boolean material(int repeats, double roll) {
        return roll < chance(repeats);
    }
}
