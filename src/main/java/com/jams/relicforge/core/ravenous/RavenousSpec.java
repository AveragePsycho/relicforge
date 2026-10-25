package com.jams.relicforge.core.ravenous;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Ravenous Edge's numbers (core.rite.RavenousRite), read from its parameters.
 *
 * @param feed        meals a branch needs to open (it grows at three and eight times that)
 * @param branches    branches it can grow
 * @param fusion      whether two grown branches can fuse (Fabled up): both work half again as hard
 * @param finalMeals  meals in all until its final form (Mythic; 0 for none)
 * @param picky       the picky_eater modifier: its favourite counts three times, anything else every other time
 * @param glut        the glut motif: kills in quick succession stack hunger into harder hits and a heavier step
 */
public record RavenousSpec(int feed, int branches, boolean fusion, int finalMeals, boolean picky, boolean glut) {
    /**
     * Per level of a branch: how strongly it works (a share for drain, rot, bleed..., seconds for the rest). Polish P10
     * (Jams, Q20 A) doubled the rf525 numbers, which were too small to notice.
     */
    public static final double DRAIN = 0.12, EDGE = 0.3, ROT = 0.1, BLEED = 0.16, SLOW_SECONDS = 2, PULL = 0.4, BRAND_SECONDS = 3,
            RIFT_CHANCE = 0.12, PLUNDER_CHANCE = 0.12, BANE = 0.3, BANE_ALL = 0.08;
    /**
     * The gorge press (sneak-cast with a full enough belly): every grown branch works this many times as hard on what it
     * bites, and the bite deals this many times the relic's damage; it reaches {@link #GORGE_REACH} blocks in front.
     */
    public static final double GORGE = 2.5, GORGE_DAMAGE = 1.5, GORGE_REACH = 4;
    /** A fused branch works this much harder; the final form, every branch this much harder and every hit this much. */
    public static final double FUSED = 1.5, FINAL_BRANCHES = 1.5, FINAL_HIT = 0.2;
    /** Glut: stacks at most, the hit per stack, the slow per stack, how long a stack lasts. */
    public static final int GLUT_MAX = 5, GLUT_TICKS = 200;
    public static final double GLUT_HIT = 0.08, GLUT_SLOW = 0.05;
    /** The devour payload eats what it hits below this share of its health (a boss never). */
    public static final double DEVOUR_BELOW = 0.2;

    public static RavenousSpec of(Rite rite) {
        return new RavenousSpec(Math.max(1, rite.integer("feed", 20)), Math.max(1, rite.integer("branches", 3)), rite.flag("fusion"),
                Math.max(0, rite.integer("final", 0)), rite.flag("picky"), rite.flag("glut"));
    }

    public boolean finalForm() {
        return finalMeals > 0;
    }

    /**
     * How many meals one kill of {@code d} is worth for an edge whose favourite is {@code favourite}; a picky edge counts
     * anything else only on {@code coin} (a coin toss: half of them).
     */
    public int meals(Diet d, Diet favourite, boolean coin) {
        if (!picky || favourite == null) return 1;
        return d == favourite ? 3 : coin ? 1 : 0;
    }
}
