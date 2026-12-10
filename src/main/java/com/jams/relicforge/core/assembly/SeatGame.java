package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.workshop.FittingSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Assemblies Q11 A: seating a part at the Assembly Bench, a two-second gesture whose input the server replays (as every
 * forging game's is). The client logs one sample a tick: how far the mouse turned around the part (centiradians, signed)
 * and whether the button is down. The same seed and log always give the same score, so the server's replay stands.
 *
 * <ul>
 *   <li><b>Thread</b> (barrels, muzzles, nozzles): hold and circle a turn and a half, then let go. Turning faster than
 *       {@link #CROSS} a tick cross-threads it.</li>
 *   <li><b>Wind</b> (wraps, grips, coils): hold and circle two turns at an even pace.</li>
 *   <li><b>Press</b> and <b>Buckle</b> (stocks, grips, tanks; guards, hafts, padding; straps): hold while the part slides
 *       home and let go as it bottoms out.</li>
 *   <li><b>Pin</b> and <b>Set</b> (locks, drives, seats; gems, bezels): the part rocks, click as the holes line up.</li>
 *   <li><b>Peen</b> (pommels, inlay): three blows, each as the rocking work comes level.</li>
 * </ul>
 */
public final class SeatGame {
    /** Ticks the gesture may take at most; the log is cut there. */
    public static final int TICKS = 60;
    /** A thread turned faster than this (radians a tick) cross-threads. */
    public static final double CROSS = 0.9;

    private SeatGame() {}

    /** One tick of input: the mouse's turn around the part, in centiradians, and the button. */
    public record Sample(int turn, boolean down) {
        public int encode() {
            return turn * 2 + (down ? 1 : 0);
        }

        public static Sample decode(int v) {
            return new Sample(Math.floorDiv(v, 2), Math.floorMod(v, 2) == 1);
        }
    }

    /** What the gesture is set up as from its seed: the press's slide speed, the rock's pace and phase. */
    public record Setup(double slide, double rock, double phase) {
        public static Setup of(long seed) {
            SeededRandom r = new SeededRandom(seed).fork("seat");
            return new Setup(0.035 + 0.02 * r.nextDouble(), 0.22 + 0.12 * r.nextDouble(), r.nextDouble() * Math.PI * 2);
        }

        /** The rocking work's tilt at tick {@code t}, -1..1 (0 is level, where the holes line up). */
        public double tilt(int t) {
            return Math.sin(rock * t + phase);
        }

        /** Ticks a held press takes to bottom out. */
        public int bottom() {
            return (int) Math.ceil(1 / slide);
        }
    }

    /** How a seating went: its score, the seat it gives, and whether a thread crossed. */
    public record Result(double score, Seat seat, boolean crossed) {}

    /** The gesture a fitting is seated with (a forged piece's fittings, "One bench for every forged piece"). */
    public static Gesture of(FittingSlot slot) {
        return switch (slot) {
            case POMMEL, INLAY -> Gesture.PEEN;
            case GRIP, WRAP, COIL -> Gesture.WIND;
            case STRAPS -> Gesture.BUCKLE;
            case GEM, BEZEL, LENS -> Gesture.SET;
            default -> Gesture.PRESS; // guard, haft, padding
        };
    }

    /**
     * Replays a gesture. {@code window} widens every tolerance (a crouched partner at the vise: 1.3; the bench's level
     * also helps a little).
     */
    public static Result replay(Gesture g, long seed, double window, List<Sample> log) {
        Setup s = Setup.of(seed);
        List<Sample> in = log.size() > TICKS ? log.subList(0, TICKS) : log;
        double w = Math.max(0.5, window);
        double score;
        boolean crossed = false;
        switch (g) {
            case THREAD, WIND -> {
                double target = g == Gesture.THREAD ? 3 * Math.PI : 4 * Math.PI;
                double total = 0;
                int crosses = 0;
                List<Double> rates = new ArrayList<>();
                boolean started = false;
                for (Sample x : in) {
                    if (!x.down()) {
                        if (started) break;
                        continue;
                    }
                    started = true;
                    double a = Math.abs(x.turn() / 100.0);
                    total += a;
                    rates.add(a);
                    if (g == Gesture.THREAD && a > CROSS * w) crosses++;
                }
                double off = Math.abs(total - target) / target;
                score = 1 - off / (0.6 * w);
                if (g == Gesture.THREAD) {
                    crossed = crosses > 0;
                    score -= 0.3 * crosses;
                } else if (rates.size() > 2) {
                    double mean = total / rates.size(), var = 0;
                    for (double r : rates) var += (r - mean) * (r - mean);
                    double cv = mean <= 0 ? 1 : Math.sqrt(var / rates.size()) / mean;
                    score -= Math.max(0, cv - 0.25 * w) * 0.8;
                }
                if (!started) score = 0;
            }
            case PRESS, BUCKLE -> {
                int held = 0, release = -1;
                boolean started = false;
                for (int t = 0; t < in.size(); t++) {
                    if (in.get(t).down()) {
                        started = true;
                        held++;
                    } else if (started) {
                        release = t;
                        break;
                    }
                }
                int bottom = s.bottom();
                if (!started) score = 0;
                else if (held < bottom) score = 0.6 * held / bottom; // let go before it was home
                else score = 1 - (held - bottom) / (8.0 * w); // held on past it: it binds
            }
            case PIN, SET, PEEN -> {
                int blows = g == Gesture.PEEN ? 3 : 1;
                double tol = g == Gesture.SET ? 0.65 : 1.0;
                double sum = 0;
                int n = 0;
                boolean was = false;
                for (int t = 0; t < in.size() && n < blows; t++) {
                    boolean d = in.get(t).down();
                    if (d && !was) {
                        sum += Math.max(0, 1 - Math.abs(s.tilt(t)) / (tol * w));
                        n++;
                    }
                    was = d;
                }
                score = n == 0 ? 0 : sum / blows;
            }
            default -> score = 0;
        }
        score = Math.max(0, Math.min(1, score));
        return new Result(score, Seat.of(score), crossed);
    }

    /** A perfect log for a gesture (tests, and the bench's "skip" stand-in for players who can't do the gesture). */
    public static List<Sample> ideal(Gesture g, long seed) {
        Setup s = Setup.of(seed);
        List<Sample> out = new ArrayList<>();
        switch (g) {
            case THREAD, WIND -> {
                double target = g == Gesture.THREAD ? 3 * Math.PI : 4 * Math.PI;
                int ticks = 30;
                int per = (int) Math.round(target / ticks * 100);
                for (int t = 0; t < ticks; t++) out.add(new Sample(per, true));
                out.add(new Sample(0, false));
            }
            case PRESS, BUCKLE -> {
                for (int t = 0; t < s.bottom(); t++) out.add(new Sample(0, true));
                out.add(new Sample(0, false));
            }
            case PIN, SET, PEEN -> {
                int blows = g == Gesture.PEEN ? 3 : 1;
                int got = 0;
                for (int t = 0; t < TICKS && got < blows; t++) {
                    boolean level = Math.abs(s.tilt(t)) < 0.15 && (out.isEmpty() || !out.get(out.size() - 1).down());
                    out.add(new Sample(0, level));
                    if (level) got++;
                }
                out.add(new Sample(0, false));
            }
        }
        return out;
    }
}
