package com.jams.relicforge.core.alchemy;

import java.util.List;

/**
 * The mortar (rf113). The reagents are ground one at a time: circle the pestle and the powder gets finer. Each
 * reagent wants a fineness band on the dial; tip it out while the needle is in the band. Slow circles barely
 * grind, steady ones grind well, and wild ones scatter powder (lost yield). Grinding past the band scorches the
 * reagent: the brew carries a drawback. Stopping lets the needle rest where it is.
 *
 * Score is yield: the mean of each reagent's grind, less what was scattered. The screen and the tests drive it the
 * same way: {@link #grind} with the pestle's speed and then {@link #tick}, twenty times a second; {@link #tip} on
 * input.
 */
public final class GrindGame {
    /** Most ticks one reagent may take before it's tipped out as it is. */
    public static final int PER_REAGENT = 300;
    /** Fineness gained per tick at a steady pace. */
    public static final double GAIN = 0.0045;
    /** Pestle speeds in radians a tick: the steady pace, and past it a wild one that scatters powder. */
    public static final double STEADY_LO = 0.12, STEADY_HI = 0.45, WILD = 0.7;
    /** How far past the band's top the powder scorches. */
    public static final double SCORCH = 0.1;
    /** The band's heart, as a share of its half-width: a tip in here is perfect (rf207). */
    public static final double PERFECT = 0.35;

    public final List<Double> targets;
    /** Half the band's width. */
    public final double half;
    private final double[] scores;
    private final boolean[] perfect, burnt;
    private int index, t, onThis, moving, steady;
    private double fineness, scatter;
    private boolean scorched;

    /**
     * @param targets each reagent's fineness (0..1), in the order they're ground
     * @param window  the lab tier's window, times any aids and the accessibility setting
     */
    public GrindGame(List<Double> targets, double window) {
        this.targets = List.copyOf(targets);
        this.half = half(window);
        this.scores = new double[targets.size()];
        this.perfect = new boolean[targets.size()];
        this.burnt = new boolean[targets.size()];
    }

    static double half(double window) {
        return Math.min(0.14, 0.055 * window);
    }

    /** The centre of reagent {@code i}'s band (kept on the dial). */
    public double target(int i) {
        return Math.max(0.25, Math.min(0.8, targets.get(i)));
    }

    /** The pestle moved {@code speed} radians around the bowl this tick. */
    public void grind(double speed) {
        if (done()) return;
        speed = Math.abs(speed);
        if (speed >= STEADY_LO * 0.5) {
            moving++;
            if (pace(speed) == 1) steady++;
        }
        double gain;
        if (speed < STEADY_LO) gain = GAIN * 0.4 * speed / STEADY_LO;
        else if (speed <= STEADY_HI) gain = GAIN;
        else gain = GAIN * 0.8;
        if (speed > WILD) scatter += Math.min(0.02, (speed - WILD) * 0.012);
        fineness = Math.min(1, fineness + gain);
        if (fineness > target(index) + half + SCORCH) {
            scorched = true;
            burnt[index] = true;
            score(0.35);
        }
    }

    /** A pestle speed's pace: 0 slow, 1 steady (grinds best), 2 brisk, 3 wild (scatters powder). */
    public static int pace(double speed) {
        speed = Math.abs(speed);
        return speed < STEADY_LO ? 0 : speed <= STEADY_HI ? 1 : speed <= WILD ? 2 : 3;
    }

    public void tick() {
        if (done()) return;
        t++;
        if (++onThis >= PER_REAGENT) tip();
    }

    /** Where the needle is against the current band: -1 short of it, 0 in it, 1 in its heart, 2 past it, 3 scorching. */
    public int zone() {
        if (done()) return -1;
        double c = target(index), f = fineness;
        if (f > c + half + SCORCH) return 3;
        if (f > c + half) return 2;
        if (Math.abs(f - c) <= half * PERFECT) return 1;
        if (f >= c - half) return 0;
        return -1;
    }

    /** Tips the current reagent out, scored by where the needle is. */
    public void tip() {
        if (done()) return;
        double c = target(index), lo = c - half, hi = c + half, f = fineness;
        double s;
        perfect[index] = Math.abs(f - c) <= half * PERFECT;
        if (perfect[index]) s = 1;
        else if (f >= lo && f <= hi) s = 1 - 0.15 * Math.abs(f - c) / half;
        else if (f < lo) s = Math.max(0, 0.8 - (lo - f) * 3);
        else s = 0.6;
        score(s);
    }

    private void score(double s) {
        scores[index] = s;
        index++;
        fineness = 0;
        onThis = 0;
    }

    public boolean done() {
        return index >= targets.size();
    }

    public int index() {
        return index;
    }

    public int reagents() {
        return targets.size();
    }

    public double fineness() {
        return fineness;
    }

    public double scatter() {
        return scatter;
    }

    public boolean scorched() {
        return scorched;
    }

    public int ticks() {
        return t;
    }

    /** Ticks left on the current reagent. */
    public int left() {
        return PER_REAGENT - onThis;
    }

    public double scoreOf(int i) {
        return scores[i];
    }

    /** Whether reagent {@code i} was tipped out in its band's heart. */
    public boolean perfect(int i) {
        return perfect[i];
    }

    /** Whether reagent {@code i} was ground past saving and scorched. */
    public boolean burnt(int i) {
        return burnt[i];
    }

    /** The share of the grinding done at a steady pace. */
    public double steadiness() {
        return moving == 0 ? 0 : steady / (double) moving;
    }

    /** The yield: the mean grind, less what was scattered (at most half). */
    public double score() {
        if (targets.isEmpty()) return 1;
        double sum = 0;
        for (double s : scores) sum += s;
        return Math.max(0, Math.min(1, sum / scores.length * (1 - Math.min(0.5, scatter))));
    }

    /** The results card (rf191): each reagent's grind, the powder scattered, any scorching. */
    public com.jams.relicforge.core.workshop.StageReport report() {
        var b = com.jams.relicforge.core.workshop.StageReport.of(score());
        int good = 0;
        for (double s : scores) if (s >= 0.85) good++;
        b.line("grind.ground", good + "/" + scores.length, com.jams.relicforge.core.workshop.StageReport.tone(good / (double) Math.max(1, scores.length), 0.99, 0.6));
        int perfects = 0;
        for (boolean p : perfect) if (p) perfects++;
        if (perfects > 0) b.line("grind.perfect", perfects + "/" + scores.length, com.jams.relicforge.core.workshop.StageReport.Tone.GOOD);
        if (moving > 0) b.line("grind.steady", com.jams.relicforge.core.workshop.StageReport.pct(steadiness()),
                com.jams.relicforge.core.workshop.StageReport.tone(steadiness(), 0.85, 0.6));
        if (scatter > 0.01) b.line("grind.scatter", com.jams.relicforge.core.workshop.StageReport.pct(Math.min(0.5, scatter)), com.jams.relicforge.core.workshop.StageReport.Tone.POOR);
        if (scorched) b.line("grind.scorched", "", com.jams.relicforge.core.workshop.StageReport.Tone.POOR);
        return b.build();
    }

    /**
     * The fewest ticks a grind can honestly take: every reagent ground up to its band at the steadiest pace, with
     * the window as wide as the accessibility setting can make it. The server turns down results sooner than this.
     */
    public static int leastTicks(List<Double> targets, double window) {
        GrindGame g = new GrindGame(targets, window * 2);
        double sum = 0;
        for (int i = 0; i < targets.size(); i++) sum += Math.max(0, g.target(i) - g.half) / GAIN;
        return (int) (sum * 0.8);
    }
}
