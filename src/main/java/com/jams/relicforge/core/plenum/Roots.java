package com.jams.relicforge.core.plenum;

import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.spine.SpineRules;

/**
 * The Blight's roots in the Plenum (Nether expansion 3.6, step 3): a Nether Hive under an overworld Hive, by the 8:1.
 * The Hive above draws on it (it ages half as fast again, its Hold keeps a reserve of Wardens, a lit thread of comb runs
 * down under its Heart); cutting the root (breaking the Nether Hive's Heart) drops the Hive above a strain band and
 * spends the reserve. Nether Hives plate the Mains they touch (a plated Main can't climb past {@link #PLATED}) and sink a
 * lit drill into the lava sea. Pure.
 */
public final class Roots {
    private Roots() {}

    /** The Nether's scale: one block there is eight here. */
    public static final int SCALE = 8;
    /** A Nether Hive is a root of an overworld Hive when its point, times eight, is this near the Heart (blocks). */
    public static final int REACH = 128;
    /** No root this near the Nether's point for the overworld spawn (the overworld's 512, over eight). */
    public static final int SPAWN_RING = HiveGrowth.SPAWN_CLEAR / SCALE;
    /** Nor this near a Nether portal. */
    public static final int PORTAL_RING = 16;
    /** An overworld Hive this old (watched ticks) rolls once for its root... */
    public static final long ROLL_AGE = HiveGrowth.DAY;
    /** ...and founds one on this share of rolls. */
    public static final double ROOT_CHANCE = 0.5;
    /** A root starts at this share of the strain of the Hive that sent it down. */
    public static final double ROOT_STRAIN = 0.75;
    /** A rooted Hive's age runs this much faster while it is watched. */
    public static final double ROOTED_AGE = 1.5;
    /** Most Wardens a rooted Hive's Hold keeps in reserve, and how often the root sends one up (ticks: half a day). */
    public static final int RESERVE_MAX = 2;
    public static final long RESERVE_EVERY = HiveGrowth.DAY / 2;
    /** How deep the thread of comb under a rooted Heart grows, starting this far under it. */
    public static final int THREAD_DEPTH = 40, THREAD_FROM = 4;
    /** How far past its territory a Nether Hive plates a Main, and the most plating it lays. */
    public static final int PLATE_REACH = 24, PLATE_MAX = 64;
    /** The most pressure a plated Main can hold: the Blight drinks the rest. */
    public static final double PLATED = 25;
    /** How far from its Heart a Nether Hive looks for the lava sea for its drill, and the sea's top (y). */
    public static final int DRILL_REACH = 40, LAVA_SEA = 31;
    /** The drill: this far under the sea's top and over it. */
    public static final int DRILL_DOWN = 5, DRILL_UP = 6;

    /** Whether a Nether Hive at (nx, nz) is a root of an overworld Hive at (ox, oz). */
    public static boolean linked(int ox, int oz, int nx, int nz) {
        double dx = (double) nx * SCALE - ox, dz = (double) nz * SCALE - oz;
        return dx * dx + dz * dz <= (double) REACH * REACH;
    }

    /** The Nether point under an overworld one. */
    public static int under(int overworld) {
        return Math.floorDiv(overworld, SCALE);
    }

    /** Whether a root may stand at Nether (nx, nz), given the overworld spawn at (sx, sz). */
    public static boolean clearOfSpawn(int nx, int nz, int sx, int sz) {
        double dx = nx - (double) sx / SCALE, dz = nz - (double) sz / SCALE;
        return dx * dx + dz * dz >= (double) SPAWN_RING * SPAWN_RING;
    }

    /**
     * Whether an overworld Hive rolls for its root now: once, a day old, and (calm) only once it has been wounded and
     * left standing, so a Hive nobody touched never reaches down on its own.
     */
    public static boolean rolls(long watched, boolean rolled, boolean calm, boolean stirred) {
        return !rolled && watched >= ROLL_AGE && (!calm || stirred);
    }

    /** The strain a Hive at {@code strain} falls to when its root is cut: the top of the band under its own (half, in the first). */
    public static int cutTo(int strain) {
        int band = SpineRules.band(strain);
        if (band == 0) return strain / 2;
        return SpineRules.BAND_FROM[band] - 1;
    }

    /**
     * How a cut takes {@code drop} strain off a Hive: from its start first ({@code start} of it), then from its watched
     * age (two strain a day). Returns {start lost, watched ticks lost}.
     */
    public static long[] cutFrom(int drop, int start, long watched) {
        int fromStart = Math.min(Math.max(0, drop), Math.max(0, start));
        long rest = Math.max(0, drop) - fromStart;
        long ticks = Math.min(Math.max(0, watched), rest * HiveGrowth.DAY / 2);
        return new long[] {fromStart, ticks};
    }

    /** A Main's pressure, plated or not. */
    public static double plated(double pressure, boolean plated) {
        return plated ? Math.min(pressure, PLATED) : pressure;
    }

    /** Extra watched ticks a rooted Hive gets on a beat of {@code beat} ticks. */
    public static long rootedExtra(long beat) {
        return Math.round(beat * (ROOTED_AGE - 1));
    }
}
