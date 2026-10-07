package com.jams.relicforge.core.control;

/**
 * The numbers behind Quicksand (rf97d): the ground where the power lands turns to sucking sand for a
 * while. Creatures in it wade slowly and sink; once their heads go under they start to smother; when it
 * sets again they are pushed back up on top, except that with the Deep motif the pit is deeper and a
 * creature (never a player) still under when it sets stays entombed. The caster walks on it as ground.
 * Ticks throughout; distances in blocks.
 */
public final class QuicksandRules {
    private QuicksandRules() {}

    /** Layers of ground that turn: the top two, or four with Deep. */
    public static int depth(boolean deep) {
        return deep ? 4 : 2;
    }

    /** How much of their speed creatures keep wading through it, sideways and up and down. */
    public static final double WADE = 0.4, SINK = 0.18;
    /** Deep sand drags harder. */
    public static final double DEEP_SINK = 0.26;
    /** A struggling player (jumping) gains this much lift a tick, more with Might; enough with a few points to climb out of two layers. */
    public static double climb(double might) {
        return 0.05 * (1 + 0.03 * Math.max(0, might));
    }
    /** Head under: this much damage a second (vanilla suffocation is 1 a half second). */
    public static final float SMOTHER = 1f;
    public static final int SMOTHER_TICKS = 20;
    /** Blocks this hard or harder never turn (stone 1.5 does; obsidian doesn't). */
    public static final float MAX_HARDNESS = 3f;

    /** Ticks the ground stays loose: the relic's seconds (at least two). */
    public static int ticks(double seconds) {
        return (int) Math.round(Math.max(2, seconds) * 20);
    }

    /**
     * The settling ring: blocks turn from the middle out, one block of radius every this many ticks, and set
     * again in the same order, so the edge is the last to go and the first to firm up.
     */
    public static final int SPREAD_TICKS = 2;

    public static int turnDelay(double dist) {
        return (int) Math.round(Math.max(0, dist) * SPREAD_TICKS);
    }

    /**
     * How far the top of a loose block has slumped and how it heaves, at {@code time} ticks: a slow
     * swell across the pit (blocks out of step by where they are), never above the surface it was.
     */
    public static double slump(int x, int z, double time, double age) {
        double settle = Math.min(1, Math.max(0, age) / 10.0);
        double swell = 0.035 * Math.sin(time * 0.12 + x * 1.3 + z * 0.9) + 0.025 * Math.sin(time * 0.07 - x * 0.6 + z * 1.7);
        return settle * (0.12 + swell);
    }
}
