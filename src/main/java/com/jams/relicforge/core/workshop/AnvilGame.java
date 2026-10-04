package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * The Anvil. A marker sweeps back and forth along a bar; each strike should land while it crosses
 * the glowing mark. A strike in the inner third of the window is perfect, the rest of the window
 * good, outside it a miss. Each strike moves the mark and quickens the marker. Waiting two full
 * sweeps without striking counts as a miss.
 *
 * Form is the average strike, lifted by the longest streak of hits. Time is in ticks and may be
 * fractional (the screen advances it every frame).
 */
public final class AnvilGame {
    public static final int STRIKES = 8;
    static final double SPEED = 0.022;
    static final double QUICKEN = 1.07;

    public final double window;
    private final SeededRandom rng;
    private final List<Double> hits = new ArrayList<>();
    private double time, strikeStart, speed = SPEED, phase, mark;
    private int streak, longest;

    /** One strike's result. */
    public enum Hit { PERFECT, GOOD, MISS }

    public AnvilGame(double window, long seed) {
        this.window = Math.min(0.2, 0.075 * window);
        this.rng = new SeededRandom(seed).fork("anvil");
        this.phase = rng.nextDouble();
        this.mark = nextMark();
    }

    private double nextMark() {
        return 0.15 + 0.7 * rng.nextDouble();
    }

    /** Advances the clock; a strike not made in two sweeps is a miss. Returns a miss if one happened. */
    public Hit advance(double ticks) {
        if (done()) return null;
        time += ticks;
        if (time - strikeStart > 2 * period()) return record(0);
        return null;
    }

    /** One full sweep there and back, in ticks. */
    public double period() {
        return 2 / speed;
    }

    /** Where the marker is now, 0..1. */
    public double marker() {
        double x = (phase + speed * (time - strikeStart)) % 2;
        return x <= 1 ? x : 2 - x;
    }

    public double mark() {
        return mark;
    }

    public Hit strike() {
        if (done()) return null;
        double err = Math.abs(marker() - mark);
        double q = err <= window / 3 ? 1 : err <= window ? 1 - 0.4 * (err - window / 3) / (window * 2 / 3) : 0;
        return record(q);
    }

    private Hit record(double q) {
        hits.add(q);
        streak = q > 0 ? streak + 1 : 0;
        longest = Math.max(longest, streak);
        phase = marker();
        strikeStart = time;
        speed *= QUICKEN;
        mark = nextMark();
        return q >= 1 ? Hit.PERFECT : q > 0 ? Hit.GOOD : Hit.MISS;
    }

    public boolean done() {
        return hits.size() >= STRIKES;
    }

    public int struck() {
        return hits.size();
    }

    public int streak() {
        return streak;
    }

    public double form() {
        if (hits.isEmpty()) return 0;
        double sum = 0;
        for (double h : hits) sum += h;
        return Math.min(1, sum / STRIKES * (0.85 + 0.15 * longest / (double) STRIKES));
    }
}
