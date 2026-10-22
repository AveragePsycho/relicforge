package com.jams.relicforge.fight;

import net.minecraft.world.entity.Entity;

/**
 * rf489: what a boss with fight machinery of its own tells the shared fight reader ({@link BossFights}). A boss that
 * isn't one of these is read with the defaults: players within reach of it are its fighters, it answers whenever no
 * answer is being told, and its health is held on {@link com.jams.relicforge.core.fight.FightRead#LINES}.
 */
public interface FightHost {
    /**
     * The lowest its health may go now, by its own stages (a Mutant's: held on its next line until it has changed), or
     * -1 for no line; {@link Double#NaN} to be held on the shared lines instead.
     */
    default double fightFloor() {
        return Double.NaN;
    }

    /** Whether {@code e} is fighting it (in its room, say). */
    default boolean fighting(Entity e) {
        return true;
    }

    /** Whether it's free to answer how it's fought now (not mid-move). */
    default boolean freeToAnswer() {
        return true;
    }

    /** The shortest fight it means to give, seconds, or NaN for its kind's. */
    default double paceSeconds() {
        return Double.NaN;
    }
}
