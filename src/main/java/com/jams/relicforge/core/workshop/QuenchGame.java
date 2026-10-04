package com.jams.relicforge.core.workshop;

/**
 * The Quench Trough. The player picks a medium, then watches the work cool from its current heat
 * and plunges it at the moment they choose. Quenching hotter than the medium's ideal sets it
 * harder but more brittle; cooler, softer but sound. Left too long (below 0.15) it quenches itself,
 * soft. The score is how close to the ideal it went in, within a window the tier widens.
 */
public final class QuenchGame {
    public static final double FLOOR = 0.15;
    static final double COOL_TICKS = 90;

    public final Medium medium;
    public final double window;
    private final double start;
    private double time;
    private double quenchedAt = -1;

    public QuenchGame(Medium medium, double heat, double window) {
        this.medium = medium;
        this.start = Math.max(0, Math.min(1, heat));
        this.window = Math.min(0.5, 0.2 * window);
    }

    public void advance(double ticks) {
        if (done()) return;
        time += ticks;
        if (temperature() <= FLOOR) quench();
    }

    public double temperature() {
        return quenchedAt >= 0 ? quenchedAt : start * Math.exp(-time / COOL_TICKS);
    }

    public void quench() {
        if (!done()) quenchedAt = Math.max(0, start * Math.exp(-time / COOL_TICKS));
    }

    public boolean done() {
        return quenchedAt >= 0;
    }

    /** 0..1: how well timed. */
    public double score() {
        return score(medium, temperature(), window);
    }

    public double hardness() {
        return hardness(medium, temperature());
    }

    public double brittleness() {
        return brittleness(medium, temperature());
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

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
