package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The sealing bench (rf113). Two beats: pour the wax (hold, and let go with the cup at the line), then press the
 * seal (the stamp swings over the flask; press as it passes the mark). The form (draught, splash, oil) is chosen on
 * the bench before sealing.
 *
 * Score is the seal: half the pour, half the press. A good seal keeps the brew full strength for longer
 * ({@link Brewing#keepDays}). Driven like the forge games: {@link #pour} with whether the button is held, then
 * {@link #tick}, twenty times a second; {@link #press} on input.
 */
public final class SealGame {
    public static final int LIMIT = 600;
    /** Where the wax should come to, and where the stamp should land. */
    public static final double POUR_TARGET = 0.62, MARK = 0.5;
    static final double POUR_RATE = 0.011;

    public final double pourHalf, pressHalf;
    private final double swing, phase;
    private boolean pouring, poured, pressed;
    private double wax, pourScore, pressScore, cursor;
    private int t;

    public SealGame(double window, long seed) {
        this.pourHalf = Math.min(0.12, 0.05 * window);
        this.pressHalf = Math.min(0.12, 0.045 * window);
        SeededRandom rng = new SeededRandom(seed).fork("seal");
        this.swing = rng.nextDouble(0.09, 0.13);
        this.phase = rng.nextDouble(0, Math.PI * 2);
        this.cursor = 0.5 + 0.5 * Math.sin(phase);
    }

    /** Whether the pour button is held this tick. Letting go after pouring ends the pour. */
    public void pour(boolean holding) {
        if (poured || done()) return;
        if (holding) {
            pouring = true;
        } else if (pouring) {
            endPour();
        }
    }

    private void endPour() {
        poured = true;
        pouring = false;
        double lo = POUR_TARGET - pourHalf, hi = POUR_TARGET + pourHalf;
        if (wax >= lo && wax <= hi) pourScore = 1 - 0.15 * Math.abs(wax - POUR_TARGET) / pourHalf;
        else if (wax < lo) pourScore = Math.max(0, 0.8 - (lo - wax) * 3);
        else pourScore = Math.max(0.2, 0.7 - (wax - hi) * 3);
    }

    public void tick() {
        if (done()) return;
        t++;
        if (pouring) {
            wax = Math.min(1, wax + POUR_RATE * (1 + 0.35 * Math.sin(t / 5.0)));
            if (wax >= 1) endPour();
        }
        if (poured) cursor = 0.5 + 0.5 * Math.sin(phase + t * swing);
        if (t >= LIMIT) {
            if (!poured) endPour();
            pressed = true;
        }
    }

    /** Presses the seal now (only once the wax is poured). */
    public void press() {
        if (!poured || pressed) return;
        pressed = true;
        double d = Math.abs(cursor - MARK);
        pressScore = d <= pressHalf ? 1 - 0.15 * d / pressHalf : Math.max(0, 0.8 - (d - pressHalf) * 4);
    }

    public boolean done() {
        return pressed;
    }

    public boolean poured() {
        return poured;
    }

    public boolean pouring() {
        return pouring;
    }

    public double wax() {
        return wax;
    }

    public double cursor() {
        return cursor;
    }

    public int ticks() {
        return t;
    }

    public double score() {
        return Math.max(0, Math.min(1, 0.5 * pourScore + 0.5 * pressScore));
    }

    /** Fewest ticks a seal can honestly take: the wax poured to the line at the fastest it flows. */
    public static int leastTicks() {
        return (int) ((POUR_TARGET - 0.12) / (POUR_RATE * 1.35));
    }
}
