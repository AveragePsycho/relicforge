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
 * From the third strike on, some marks call for the heavy hammer (rf191): strike them heavy, the
 * rest light. The wrong hammer lands at most a glancing blow (half). Perfect strikes in a row make
 * the anvil ring: from the third, each one adds {@link #RING} to the form.
 *
 * Form is the average strike, lifted by the longest streak of hits and the ringing. Time is in ticks
 * and may be fractional (the screen advances it every frame).
 *
 * <p>rf516, twists ({@link #twist}), counted in strikes: a golden strike whose sweet spot is half as wide (land it dead
 * centre with the right hammer), or double time, three strikes at {@link #DOUBLE_TIME} the speed (land two).
 */
public final class AnvilGame {
    public static final int STRIKES = 8;
    static final double SPEED = 0.022;
    static final double QUICKEN = 1.07;
    /** Form for each perfect strike past the second in a row (rf191). */
    public static final double RING = 0.02;
    /** Chance a mark (third strike on) calls for the heavy hammer. */
    static final double HEAVY = 0.4;

    public final double window;
    private final SeededRandom rng;
    private final List<Double> hits = new ArrayList<>();
    private double time, strikeStart, speed = SPEED, phase, mark;
    private int streak, longest, perfectRun, rings, wrongHammer;
    private boolean heavy;
    private final long seed;
    private TwistRun twist = TwistRun.none();
    /** rf516: how much faster the marker runs in double time. */
    public static final double DOUBLE_TIME = 1.5;

    /** One strike's result. */
    public enum Hit { PERFECT, GOOD, MISS }

    public AnvilGame(double window, long seed) {
        this.window = Math.min(0.2, 0.075 * window);
        this.seed = seed;
        this.rng = new SeededRandom(seed).fork("anvil");
        this.phase = rng.nextDouble();
        this.mark = nextMark();
    }

    /** rf516: sets the twist (before the first strike): a golden strike from the third to the sixth, double time from the third to the fifth. */
    public AnvilGame twist(Twist t) {
        if (t == null || !t.any() || !hits.isEmpty()) return this;
        twist = switch (t) {
            case GOLDEN_STRIKE -> new TwistRun(t, t.startTick(seed, 2, 5), 1, 1);
            case DOUBLE_TIME -> new TwistRun(t, t.startTick(seed, 2, 4), 3, 2);
            default -> new TwistRun(t, 0, 1, 1);
        };
        return this;
    }

    public TwistRun twistRun() {
        return twist;
    }

    /** rf516: whether strike {@code i} (0 for the first) is in the twist's run. */
    public boolean twisted(int i) {
        return twist.twist.stage == Stage.SHAPE && twist.during(i);
    }

    /** rf516: whether the strike to come is the golden one. */
    public boolean golden() {
        return twist.twist == Twist.GOLDEN_STRIKE && twisted(hits.size());
    }

    /** rf516: whether the strike to come is in double time. */
    public boolean doubleTime() {
        return twist.twist == Twist.DOUBLE_TIME && twisted(hits.size());
    }

    /** The marker's speed for the strike to come. */
    private double speedNow() {
        return doubleTime() ? speed * DOUBLE_TIME : speed;
    }

    private double nextMark() {
        return 0.15 + 0.7 * rng.nextDouble();
    }

    /** Advances the clock; a strike not made in two sweeps is a miss. Returns a miss if one happened. */
    public Hit advance(double ticks) {
        if (done()) return null;
        time += ticks;
        if (time - strikeStart > 2 * period()) return record(0, false);
        return null;
    }

    /** One full sweep there and back, in ticks. */
    public double period() {
        return 2 / speedNow();
    }

    /** Where the marker is now, 0..1. */
    public double marker() {
        double x = (phase + speedNow() * (time - strikeStart)) % 2;
        return x <= 1 ? x : 2 - x;
    }

    public double mark() {
        return mark;
    }

    /** A light strike. */
    public Hit strike() {
        return strike(false);
    }

    /** A strike with the light or the heavy hammer. */
    public Hit strike(boolean heavyHammer) {
        if (done()) return null;
        double err = Math.abs(marker() - mark);
        double q = err <= window / 3 ? 1 : err <= window ? 1 - 0.4 * (err - window / 3) / (window * 2 / 3) : 0;
        if (q > 0 && heavyHammer != heavy) {
            q = Math.min(0.5, q);
            wrongHammer++;
        }
        return record(q, golden() ? err <= window / 6 && heavyHammer == heavy : q > 0);
    }

    /** Whether the mark now calls for the heavy hammer. */
    public boolean heavy() {
        return heavy;
    }

    private Hit record(double q, boolean twistOk) {
        if (twisted(hits.size())) twist.count(twistOk);
        double at = marker(); // where the marker stood, at the speed of the strike just made
        hits.add(q);
        if (done()) twist.finish();
        streak = q > 0 ? streak + 1 : 0;
        longest = Math.max(longest, streak);
        perfectRun = q >= 1 ? perfectRun + 1 : 0;
        if (perfectRun >= 3) rings++;
        phase = at;
        strikeStart = time;
        speed *= QUICKEN;
        mark = nextMark();
        heavy = hits.size() >= 2 && rng.chance(HEAVY);
        return q >= 1 ? Hit.PERFECT : q > 0 ? Hit.GOOD : Hit.MISS;
    }

    /** Perfect strikes in a row so far (three or more and the anvil rings). */
    public int perfectRun() {
        return perfectRun;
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
        return twist.apply(Math.min(1, sum / STRIKES * (0.85 + 0.15 * longest / (double) STRIKES) + RING * rings));
    }

    /** The results card: strikes by kind, wrong hammers, the longest streak and the ringing. */
    public StageReport report() {
        int perfect = 0, good = 0, miss = 0;
        for (double h : hits) {
            if (h >= 1) perfect++;
            else if (h > 0) good++;
            else miss++;
        }
        StageReport.Builder b = StageReport.of(form());
        b.line("anvil.perfect", perfect + "/" + STRIKES, StageReport.tone(perfect / (double) STRIKES, 0.75, 0.4));
        if (good > 0) b.line("anvil.good", good, StageReport.Tone.FAIR);
        if (miss > 0) b.line("anvil.miss", miss, StageReport.Tone.POOR);
        if (wrongHammer > 0) b.line("anvil.wrong", wrongHammer, StageReport.Tone.POOR);
        b.line("anvil.streak", longest, StageReport.tone(longest / (double) STRIKES, 0.99, 0.5));
        if (rings > 0) b.line("anvil.rings", rings, StageReport.Tone.GOOD);
        twist.report(b);
        return b.build();
    }
}
