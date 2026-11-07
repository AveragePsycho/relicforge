package com.jams.relicforge.core.workshop.bench;

/**
 * A damped spring (minigame visual pass): what makes the bench's tools feel like they have weight. A hammer head, a
 * dial's needle, a tipping crucible all chase their target through a spring instead of snapping to it, so they lag,
 * overshoot a little and settle. Ticked twenty times a second; {@link #at} smooths between ticks.
 */
public final class Spring {
    /** Where it is, how fast it moves, and where it wants to be. */
    public double pos, vel, target;
    private double last;
    /** Stiffness (pull per unit off target per tick) and damping (share of speed kept per tick). */
    public final double k, keep;

    public Spring(double start, double k, double keep) {
        this.pos = this.last = this.target = start;
        this.k = k;
        this.keep = keep;
    }

    /** A lively spring: quick, with a small overshoot. */
    public static Spring snappy(double start) {
        return new Spring(start, 0.35, 0.6);
    }

    /** A heavy spring: slower, a gentle overshoot (a crucible, a big wheel). */
    public static Spring heavy(double start) {
        return new Spring(start, 0.12, 0.78);
    }

    public Spring to(double target) {
        this.target = target;
        return this;
    }

    /** A shove: adds speed (a blow knocks the needle, a dropped piece bounces). */
    public void kick(double v) {
        vel += v;
    }

    public void tick() {
        last = pos;
        vel = (vel + (target - pos) * k) * keep;
        pos += vel;
    }

    /** Snaps it to {@code v}, still. */
    public void set(double v) {
        pos = last = target = v;
        vel = 0;
    }

    /** Its place between the last tick and this one ({@code partial} 0 to 1). */
    public double at(float partial) {
        return last + (pos - last) * partial;
    }
}
