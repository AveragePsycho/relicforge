package com.jams.relicforge.core.fate;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Fateweaver rite's numbers (core.rite.FateweaverRite), read from its parameters.
 *
 * @param ties        threads it holds at once (the oldest snaps for a new one)
 * @param share       what a blow on one tied creature deals the other, as a share of it
 * @param seconds     how long a thread holds
 * @param reach       blocks a cast picks a creature or block from
 * @param length      blocks a creature tied to a block may stray from it
 * @param doom        seconds a cut thread's creature can't be healed
 * @param fabled      whether its loom lays patterns (Fabled and up)
 * @param mythic      whether it can cut a boss's thread (Mythic: the boss can't heal for the fight)
 * @param pattern     creatures a chain or web ties at most
 */
public record FateSpec(int ties, double share, int seconds, double reach, double length, int doom, boolean fabled, boolean mythic,
                       int pattern) {

    /** A Mythic cut boss stays doomed this long (a fight's worth). */
    public static final int BOSS_DOOM_SECONDS = 300;
    /** A doomed creature takes blows this much harder. */
    public static final double DOOM_MULT = 1.15;

    public static FateSpec of(Rite rite) {
        return new FateSpec(Math.max(1, rite.integer("ties", 2)), Math.max(0, Math.min(1, rite.num("share", 0.5))),
                Math.max(1, rite.integer("seconds", 20)), Math.max(4, rite.num("reach", 16)), Math.max(2, rite.num("length", 5)),
                Math.max(1, rite.integer("doom", 20)), rite.flag("fabled"), rite.flag("mythic"), Math.max(2, rite.integer("pattern", 4)));
    }

    /** Seconds a cut leaves {@code boss} doomed: a boss only to a Mythic loom (0: not at all). */
    public int doomSeconds(boolean boss) {
        if (!boss) return doom;
        return mythic ? BOSS_DOOM_SECONDS : 0;
    }
}
