package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The Quench Trough, in two parts.
 *
 * <p><b>Plunge.</b> The player picks a medium, then watches the work cool from its current heat and
 * plunges it at the moment they choose. Quenching hotter than the medium's ideal sets it harder but
 * more brittle; cooler, softer but sound. Left too long (below 0.15) it goes in by itself.
 *
 * <p><b>Hold.</b> Under the surface the medium boils against the work and shoves it about: a
 * wandering push with sudden bursts, rougher in water than oil, roughest in essence, and rougher
 * the hotter it went in. The player leans against it ({@link #lean} -1, 0 or 1 each tick) to keep
 * the work level, in a band the tier widens. Time spent level is its steadiness; a work held
 * badly comes out warped (a little softer, and more brittle unless it's oil).
 *
 * <p>The score is the plunge's timing (60%) and the hold's steadiness (40%). The screen and the
 * tests drive it the same way: {@link #lean} on input, {@link #advance} twenty times a second.
 */
public final class QuenchGame {
    public static final double FLOOR = 0.15;
    static final double COOL_TICKS = 90;
    public static final int HOLD_TICKS = 100;
    static final double TIMING_SHARE = 0.6;
    /** How much each lean pushes, per tick. */
    static final double LEAN = 0.011;

    public final Medium medium;
    /** Half the timing window, in temperature. */
    public final double window;
    /** Half the level band, in tilt (the gauge runs -1..1). */
    public final double band;
    private final double start;
    private final SeededRandom boil;
    private double time;
    private double quenchedAt = -1;
    private int held, level, lean;
    private double tilt, velocity, drift;

    public QuenchGame(Medium medium, double heat, double window) {
        this(medium, heat, window, 0);
    }

    public QuenchGame(Medium medium, double heat, double window, long seed) {
        this.medium = medium;
        this.start = Math.max(0, Math.min(1, heat));
        this.window = Math.min(0.5, 0.2 * window);
        this.band = Math.min(0.5, 0.3 * window);
        this.boil = new SeededRandom(seed).fork("boil");
    }

    /** -1, 0 or 1: which way the player is leaning this tick. */
    public void lean(int direction) {
        lean = Integer.signum(direction);
    }

    public void advance(double ticks) {
        for (int i = 0; i < (int) Math.round(ticks); i++) step();
    }

    private void step() {
        if (done()) return;
        if (!plunged()) {
            time++;
            if (temperature() <= FLOOR) quench();
            return;
        }
        double v = violence(medium, quenchedAt);
        drift = drift * 0.94 + boil.nextDouble(-1, 1) * 0.07 * v;
        if (boil.chance(0.025 * v)) velocity += (boil.chance(0.5) ? 1 : -1) * boil.nextDouble(0.04, 0.08) * v;
        velocity += drift * 0.03 + lean * LEAN;
        velocity *= 0.9;
        tilt += velocity;
        if (Math.abs(tilt) > 1) {
            tilt = Math.signum(tilt);
            velocity = 0;
        }
        if (Math.abs(tilt) <= band) level++;
        held++;
    }

    /** How hard the medium boils against work plunged at {@code t}. */
    public static double violence(Medium m, double t) {
        double base = switch (m) {
            case WATER -> 1.0;
            case OIL -> 0.65;
            case ESSENCE -> 1.35;
        };
        return base * (0.6 + 0.8 * t);
    }

    public double temperature() {
        return quenchedAt >= 0 ? quenchedAt : start * Math.exp(-time / COOL_TICKS);
    }

    /** Plunges it now (it can only go in once). */
    public void quench() {
        if (!plunged()) quenchedAt = Math.max(0, start * Math.exp(-time / COOL_TICKS));
    }

    public boolean plunged() {
        return quenchedAt >= 0;
    }

    public boolean done() {
        return plunged() && held >= HOLD_TICKS;
    }

    /** -1..1: how far the work leans; 0 is level. */
    public double tilt() {
        return tilt;
    }

    public boolean level() {
        return Math.abs(tilt) <= band;
    }

    /** 0..1 of the hold gone. */
    public double holdProgress() {
        return held / (double) HOLD_TICKS;
    }

    /** 0..1: how well the plunge was timed. */
    public double timing() {
        return score(medium, temperature(), window);
    }

    /** 0..1: how much of the hold (so far) it spent level. */
    public double steadiness() {
        return held == 0 ? 1 : level / (double) held;
    }

    /** 0..1: the stage's score. */
    public double score() {
        return total(timing(), steadiness());
    }

    public double hardness() {
        return hardness(medium, temperature(), steadiness());
    }

    public double brittleness() {
        return brittleness(medium, temperature(), steadiness());
    }

    public static double total(double timing, double steadiness) {
        return clamp(TIMING_SHARE * clamp(timing) + (1 - TIMING_SHARE) * clamp(steadiness));
    }

    public static double score(Medium m, double t, double window) {
        return clamp(1 - Math.abs(t - m.ideal) / window);
    }

    public static double hardness(Medium m, double t) {
        return clamp((0.7 + 1.2 * (t - m.ideal)) * m.hardness);
    }

    public static double brittleness(Medium m, double t) {
        return m == Medium.OIL ? 0 : clamp(m.brittleness + 2.2 * Math.max(0, t - m.ideal));
    }

    /** Hardness after the hold: a warped work sets up to a tenth softer. */
    public static double hardness(Medium m, double t, double steadiness) {
        return clamp(hardness(m, t) * (0.9 + 0.1 * clamp(steadiness)));
    }

    /** Brittleness after the hold: warping adds up to a fifth (oil still never cracks). */
    public static double brittleness(Medium m, double t, double steadiness) {
        return m == Medium.OIL ? 0 : clamp(brittleness(m, t) + 0.2 * (1 - clamp(steadiness)));
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
