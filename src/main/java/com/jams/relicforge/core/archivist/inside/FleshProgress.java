package com.jams.relicforge.core.archivist.inside;

import java.util.Arrays;

/**
 * Where ring one's obstacles stand (blight/archivist-inside-design.md G3A, {@link FleshPlan}): the Font poured into each
 * crust wall and which are burnt through (for good, until the fight resets), and when each cyst burst (on the rings'
 * clock; it grows back {@link FleshPlan#CYST_REGROW} later). The gates need nothing kept: they go by the clock. Pure; the
 * server's saved data keeps it.
 */
public final class FleshProgress {
    static final int D = RingPlan.DISTRICTS;

    public final double[] crustPoured = new double[D * FleshPlan.MAX_WALLS];
    public final boolean[] crustBurnt = new boolean[D * FleshPlan.MAX_WALLS];
    /** When each cyst burst, or -1 while it stands whole. */
    public final long[] cystAt = new long[D * FleshPlan.MAX_CYSTS];

    public FleshProgress() {
        Arrays.fill(cystAt, -1);
    }

    public FleshProgress copy() {
        FleshProgress p = new FleshProgress();
        System.arraycopy(crustPoured, 0, p.crustPoured, 0, crustPoured.length);
        System.arraycopy(crustBurnt, 0, p.crustBurnt, 0, crustBurnt.length);
        System.arraycopy(cystAt, 0, p.cystAt, 0, cystAt.length);
        return p;
    }

    /** Everything as it was before anyone went inside. */
    public void reset() {
        Arrays.fill(crustPoured, 0);
        Arrays.fill(crustBurnt, false);
        Arrays.fill(cystAt, -1);
    }

    public boolean burnt(int d, int wall) {
        return wall >= 0 && wall < FleshPlan.MAX_WALLS && crustBurnt[d * FleshPlan.MAX_WALLS + wall];
    }

    /** How far crust wall (d, wall) is burnt, 0..1. */
    public double burning(int d, int wall) {
        return burnt(d, wall) ? 1 : crustPoured[d * FleshPlan.MAX_WALLS + wall] / FleshPlan.CRUST;
    }

    /** What pouring did to a crust wall: the share it took, and whether it burnt through. */
    public record Poured(double used, boolean burnt) {}

    /** Pours up to {@code amount} of share into crust wall (d, wall). */
    public Poured pourCrust(int d, int wall, double amount) {
        if (wall < 0 || wall >= FleshPlan.MAX_WALLS || amount <= 0 || burnt(d, wall)) return new Poured(0, false);
        int k = d * FleshPlan.MAX_WALLS + wall;
        double used = Math.min(amount, FleshPlan.CRUST - crustPoured[k]);
        crustPoured[k] += used;
        if (crustPoured[k] >= FleshPlan.CRUST - 1e-9) {
            crustBurnt[k] = true;
            return new Poured(used, true);
        }
        return new Poured(used, false);
    }

    /** Whether cyst (d, i) lies burst at tick {@code now}. */
    public boolean burst(int d, int i, long now) {
        if (i < 0 || i >= FleshPlan.MAX_CYSTS) return false;
        long t = cystAt[d * FleshPlan.MAX_CYSTS + i];
        return t >= 0 && now >= t && now - t < FleshPlan.CYST_REGROW;
    }

    /** Cyst (d, i) bursts at tick {@code now}; false if it already lay burst. */
    public boolean burstCyst(int d, int i, long now) {
        if (i < 0 || i >= FleshPlan.MAX_CYSTS || burst(d, i, now)) return false;
        cystAt[d * FleshPlan.MAX_CYSTS + i] = now;
        return true;
    }

    /** Cysts grown back by {@code now} are forgotten; returns them as d * MAX_CYSTS + i, for redrawing. */
    public int[] regrow(long now) {
        int[] out = new int[0];
        for (int k = 0; k < cystAt.length; k++) {
            long t = cystAt[k];
            if (t < 0 || (now >= t && now - t < FleshPlan.CYST_REGROW)) continue;
            cystAt[k] = -1;
            out = Arrays.copyOf(out, out.length + 1);
            out[out.length - 1] = k;
        }
        return out;
    }
}
