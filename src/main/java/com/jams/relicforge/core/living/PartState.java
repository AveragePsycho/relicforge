package com.jams.relicforge.core.living;

import com.jams.relicforge.core.workshop.bench.Spring;

import java.util.HashMap;
import java.util.Map;

/**
 * Where one moving part is, ticked twenty times a second on the client (plan 01, living blocks). Cosmetic only: nothing
 * here is saved or sent. {@link #value} gives the part's pose between ticks: an angle for TURN and SWING, pixels for
 * SLIDE, the share of height lost for SQUASH.
 *
 * <ul>
 * <li>IMPULSE: a beat ({@link #kick}) eases it to full over the attack ticks; then a damped {@link Spring}, fitted to
 * the settle ticks and the overshoot, brings it back with one small swing past rest.</li>
 * <li>RUN: each beat keeps it running a while ({@link #sustain}); it spins up, holds, and spins down with the speed
 * easing out.</li>
 * <li>IDLE: turns while {@link #idle}(true) (a water wheel in water), from a phase picked by its position.</li>
 * </ul>
 */
public final class PartState {
    /** Ticks a RUN part keeps going after each beat (beats come every 10 ticks while a player works). */
    public static final int RUN_HOLD = 15;

    private final PartSpec spec;
    // IMPULSE
    private final Spring spring;
    private int attackLeft;
    private double from;
    private double v, lastV;
    // RUN and IDLE
    private double f, angle, lastAngle;
    private int runLeft;
    private boolean on;

    public PartState(PartSpec spec, long phaseSeed) {
        this.spec = spec;
        double[] kk = spec.kind() == PartSpec.Kind.IMPULSE ? fit(spec.settle(), spec.overshoot()) : new double[]{0.3, 0.6};
        this.spring = new Spring(0, kk[0], kk[1]);
        if (spec.kind() == PartSpec.Kind.IDLE) angle = lastAngle = phase(phaseSeed) * 360;
    }

    public PartSpec spec() {
        return spec;
    }

    /** A beat: an IMPULSE part swings again from where it is; a RUN part keeps running {@link #RUN_HOLD} more ticks. */
    public void kick() {
        switch (spec.kind()) {
            case IMPULSE -> {
                from = v;
                attackLeft = spec.attack();
            }
            case RUN -> sustain(RUN_HOLD);
            case IDLE -> { }
        }
    }

    /** Keeps a RUN part going for at least this many more ticks. */
    public void sustain(int ticks) {
        runLeft = Math.max(runLeft, ticks);
    }

    /** Whether an IDLE part turns (a water wheel: water touches it). */
    public void idle(boolean on) {
        this.on = on;
    }

    public void tick() {
        switch (spec.kind()) {
            case IMPULSE -> {
                lastV = v;
                if (attackLeft > 0) {
                    int a = spec.attack();
                    double t = (a - attackLeft + 1) / (double) a;
                    v = from + (1 - from) * Math.sin(t * Math.PI / 2);
                    if (--attackLeft == 0) spring.set(1);
                } else {
                    spring.to(0);
                    spring.tick();
                    v = spring.pos;
                    if (Math.abs(v) < 1e-4 && Math.abs(spring.vel) < 1e-4) spring.set(v = 0);
                }
            }
            case RUN, IDLE -> {
                boolean go = spec.kind() == PartSpec.Kind.RUN ? runLeft > 0 : on;
                if (runLeft > 0) runLeft--;
                f = go ? Math.min(1, f + 1.0 / spec.attack()) : Math.max(0, f - 1.0 / spec.settle());
                if (f < 1e-9) f = 0;
                lastAngle = angle;
                angle += speed();
                if (Math.abs(angle) > 3600) {
                    double wrap = 360 * Math.floor(angle / 360);
                    angle -= wrap;
                    lastAngle -= wrap;
                }
            }
        }
    }

    /** Degrees a tick it turns now (TURN parts), eased in and out. */
    public double speed() {
        return spec.amount() * smooth(f);
    }

    /** Its share of top speed, 0 to 1 (eased). */
    public double run() {
        return smooth(f);
    }

    /** The pose between ticks: degrees (TURN, SWING), pixels (SLIDE) or share of height lost (SQUASH). */
    public double value(float partial) {
        if (spec.motion() == PartSpec.Motion.TURN) return lastAngle + (angle - lastAngle) * partial;
        return (lastV + (v - lastV) * partial) * spec.amount();
    }

    /** True when nothing is moving (it can be drawn from the static pose and need not tick). */
    public boolean atRest() {
        return switch (spec.kind()) {
            case IMPULSE -> attackLeft == 0 && v == 0 && lastV == 0;
            case RUN, IDLE -> f == 0 && runLeft == 0 && !on && angle == lastAngle;
        };
    }

    private static double smooth(double x) {
        return x * x * (3 - 2 * x);
    }

    /** A position's phase, 0 to 1, so neighbours are out of step (a mix of the seed, not java.util.Random). */
    public static double phase(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    /** A block position packed into one seed. */
    public static long seed(int x, int y, int z) {
        return ((long) x * 3129871) ^ ((long) z * 116129781L) ^ (long) y;
    }

    // ---- the settle spring ------------------------------------------------------------------------------------

    private static final Map<Long, double[]> FITS = new HashMap<>();

    /**
     * Spring stiffness and damping (Spring.k, Spring.keep) that bring it from 1 back to rest in about {@code settle}
     * ticks with one swing past rest of about {@code overshoot}: a small search over the spring's own tick rule,
     * done once per pair.
     */
    public static synchronized double[] fit(int settle, double overshoot) {
        long key = settle * 100_000L + Math.round(overshoot * 10_000);
        double[] got = FITS.get(key);
        if (got != null) return got;
        double[] best = {0.3, 0.6};
        double bestErr = Double.MAX_VALUE;
        for (int ki = 1; ki <= 120; ki++) {
            double k = ki * 0.005;
            for (int di = 20; di <= 99; di++) {
                double keep = di * 0.01;
                double[] r = trial(k, keep, settle * 4);
                double err = Math.abs(r[0] - overshoot) * 4 + Math.abs(r[1] - settle) / settle;
                if (err < bestErr) {
                    bestErr = err;
                    best = new double[]{k, keep};
                }
            }
        }
        FITS.put(key, best);
        return best;
    }

    /** {overshoot past rest, ticks until it stays within 2%} for a spring let go at 1. */
    static double[] trial(double k, double keep, int ticks) {
        Spring s = new Spring(1, k, keep).to(0);
        double under = 0;
        int lastOut = 0;
        for (int t = 1; t <= ticks; t++) {
            s.tick();
            under = Math.max(under, -s.pos);
            if (Math.abs(s.pos) > 0.02) lastOut = t;
        }
        return new double[]{under, lastOut};
    }
}
