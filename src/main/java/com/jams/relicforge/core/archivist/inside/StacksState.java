package com.jams.relicforge.core.archivist.inside;

import java.util.Arrays;

/**
 * What ring two's ground is doing (blight/archivist-inside-design.md G3A, G4A), as far as its blocks show it: which
 * falling stacks are down (until when, by the rings' clock), how far each district's margin notes have been lit in order
 * and whether its catalogue locks are open, which pulled shelves bridge the upper stacks (until when), and how far a
 * district's reshelving has been pushed on past the Page-turn's (a test's nudge). Pure; the server keeps one with
 * {@code InsideState} and the generator draws from a copy.
 */
public final class StacksState {
    static final int D = StacksPlan.DISTRICTS;
    /** Falling stacks per district (their groups, {@link StacksPlan#fallGroups}); pulled shelves per district. */
    public static final int GROUPS = 64, BRIDGES = 4;

    final long[] fallenUntil = new long[D * GROUPS];
    final long[] pulledUntil = new long[D * BRIDGES];
    /** Margin notes lit in the order shown (0 .. {@link StacksPlan#MARKS}), and the catalogue locks open. */
    public final int[] marks = new int[D];
    public final boolean[] lockOpen = new boolean[D];
    /** Arrangements a district's reshelving section has been pushed on (by a test command). */
    public final int[] reshelveBump = new int[D];

    /** Whether falling stacks (d, g) lie fallen at time {@code t}. */
    public boolean fallen(int d, int g, long t) {
        return g >= 0 && g < GROUPS && t < fallenUntil[d * GROUPS + g];
    }

    /** Falling stacks (d, g) fall now, and lie until {@code until}. */
    public void fall(int d, int g, long until) {
        if (g >= 0 && g < GROUPS) fallenUntil[d * GROUPS + g] = until;
    }

    public long fallenUntil(int d, int g) {
        return g >= 0 && g < GROUPS ? fallenUntil[d * GROUPS + g] : 0;
    }

    /** Whether shelf (d, b) is pulled out across its gap at time {@code t}. */
    public boolean pulled(int d, int b, long t) {
        return b >= 0 && b < BRIDGES && t < pulledUntil[d * BRIDGES + b];
    }

    public void pull(int d, int b, long until) {
        if (b >= 0 && b < BRIDGES) pulledUntil[d * BRIDGES + b] = until;
    }

    public long pulledUntil(int d, int b) {
        return b >= 0 && b < BRIDGES ? pulledUntil[d * BRIDGES + b] : 0;
    }

    public StacksState copy() {
        StacksState c = new StacksState();
        System.arraycopy(fallenUntil, 0, c.fallenUntil, 0, fallenUntil.length);
        System.arraycopy(pulledUntil, 0, c.pulledUntil, 0, pulledUntil.length);
        System.arraycopy(marks, 0, c.marks, 0, D);
        System.arraycopy(lockOpen, 0, c.lockOpen, 0, D);
        System.arraycopy(reshelveBump, 0, c.reshelveBump, 0, D);
        return c;
    }

    /** For a save: when each falling stack stands again, then when each pulled shelf slides back (the rings' clock). */
    public long[] times() {
        long[] out = new long[fallenUntil.length + pulledUntil.length];
        System.arraycopy(fallenUntil, 0, out, 0, fallenUntil.length);
        System.arraycopy(pulledUntil, 0, out, fallenUntil.length, pulledUntil.length);
        return out;
    }

    /** From a save, as {@link #times()} wrote them (a shorter array, an older save, leaves the rest standing). */
    public void times(long[] in) {
        System.arraycopy(in, 0, fallenUntil, 0, Math.min(in.length, fallenUntil.length));
        if (in.length > fallenUntil.length) {
            System.arraycopy(in, fallenUntil.length, pulledUntil, 0, Math.min(in.length - fallenUntil.length, pulledUntil.length));
        }
    }

    /** Everything standing, shut and in place again. */
    public void reset() {
        Arrays.fill(fallenUntil, 0);
        Arrays.fill(pulledUntil, 0);
        Arrays.fill(marks, 0);
        Arrays.fill(lockOpen, false);
        Arrays.fill(reshelveBump, 0);
    }

    /** The ground as blocks show it at time {@code t}, on top of {@code base} (its organs). */
    public StacksPlan.View over(StacksPlan.View base, long t) {
        StacksState g = this;
        return new StacksPlan.View() {
            public boolean clean(int d) { return base.clean(d); }
            public boolean doorOpen(int d) { return base.doorOpen(d); }
            public int battery(int d, int i) { return base.battery(d, i); }
            public boolean deskClean(int d, int i) { return base.deskClean(d, i); }
            public boolean eyeOpen(int d) { return base.eyeOpen(d); }
            public int well(int d, int i) { return base.well(d, i); }
            public boolean indexLit(int d) { return base.indexLit(d); }
            public boolean padLit(int d) { return base.padLit(d); }
            public int reshelved(int d) { return Math.floorMod(StacksPlan.reshelvedAt(d, t) + g.reshelveBump[d], StacksPlan.ARRANGEMENTS); }
            public boolean fallen(int d, int i) { return g.fallen(d, i, t); }
            public int marks(int d) { return g.marks[d]; }
            public boolean lockOpen(int d) { return g.lockOpen[d]; }
            public boolean pulled(int d, int b) { return g.pulled(d, b, t); }
        };
    }
}
