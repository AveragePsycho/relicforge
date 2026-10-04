package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The Bellows Furnace. Each pump of the bellows pushes the temperature up; the fire cools by
 * itself, faster the hotter it is. Holding the band takes about three pumps a second; four or more
 * a second, held, runs it past melting. Volatile elements narrow the band and flare up on their own.
 *
 * Time spent in the band is the work's purity. Two seconds past melting is a disaster: the work
 * is lost. The screen and the tests drive it the same way: {@link #pump} on input,
 * {@link #tick} twenty times a second.
 */
public final class HeatGame {
    public static final int DURATION = 300;
    public static final double CENTRE = 0.62;
    public static final double MELT = 1.0;
    public static final int MELTDOWN_TICKS = 40;
    static final double PUMP = 0.04;
    static final double DAMPING = 0.86;

    public final double low, high, volatility;
    private final SeededRandom flares;
    private double temp = 0.1, velocity;
    private int tick, inBand, overheat;
    private boolean disaster;

    /**
     * @param volatility 0..1, from {@link Volatility}
     * @param window     the workshop tier's window times the accessibility setting
     */
    public HeatGame(double volatility, double window, long seed) {
        this.volatility = volatility;
        double half = Math.min(0.2, 0.09 * (1 - 0.45 * volatility) * window);
        this.low = CENTRE - half;
        this.high = CENTRE + half;
        this.flares = new SeededRandom(seed).fork("flares");
    }

    public void pump() {
        if (!done()) velocity += PUMP * (1 - DAMPING);
    }

    public void tick() {
        if (done()) return;
        if (flares.chance(0.004 + 0.02 * volatility)) velocity += flares.nextDouble(0.006, 0.012 + 0.012 * volatility);
        temp += velocity;
        velocity *= DAMPING;
        temp -= cooling(temp);
        if (temp < 0) temp = 0;
        if (inBand()) inBand++;
        if (temp > MELT) {
            if (++overheat >= MELTDOWN_TICKS) disaster = true;
        } else {
            overheat = Math.max(0, overheat - 2);
        }
        tick++;
    }

    static double cooling(double t) {
        return 0.002 + 0.006 * t;
    }

    public boolean inBand() {
        return temp >= low && temp <= high;
    }

    public boolean done() {
        return tick >= DURATION || disaster;
    }

    public boolean disaster() {
        return disaster;
    }

    /** 0..1: in the band for 70% of the run is full purity. */
    public double purity() {
        return Math.min(1, inBand / (DURATION * 0.7));
    }

    public double temperature() {
        return temp;
    }

    /** 0..1 of the way to a meltdown. */
    public double meltdown() {
        return overheat / (double) MELTDOWN_TICKS;
    }

    public double progress() {
        return tick / (double) DURATION;
    }
}
