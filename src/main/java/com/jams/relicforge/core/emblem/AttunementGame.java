package com.jams.relicforge.core.emblem;

import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.workshop.StageReport;

import java.util.ArrayList;
import java.util.List;

/**
 * Attunement, the Concord's minigame (Emblems, Q13). Each relic is a ring round the blank, turning at its own pace with
 * a notch; the blank's notch is at the top (angle 0). A strike (click or Space) as a ring's notch passes the top pulls
 * it one step in; {@link #STEPS} good strikes bind it. A bound ring keeps turning and slowly slips out of phase: strike
 * it again as it passes to hold it, while working on the next. The bind is made the moment every ring is bound at once.
 *
 * <p>A strike lands on every ring whose notch is in its window. A strike that lands on none is a miss, and it jars
 * the bound rings a little out of phase. Each ring can be struck once a pass, so spamming only misses. Rings whose
 * elements sing together (the synergy table) widen each other's windows; clashing ones narrow them. Higher ranks turn
 * faster.
 *
 * <p>Deterministic from its seed and the ticks of the strikes, so the server replays the client's strikes
 * ({@link #replay}) and grades the bind itself.
 */
public final class AttunementGame {
    /** Good strikes that bind a ring. */
    public static final int STEPS = 3;
    /** How long the bind may take: 20 seconds and 10 more per ring. */
    public static final int BASE_TICKS = 400, PER_RING = 200;
    /** A ring's window either side of the top, in degrees, at an accessibility widening of 1. */
    public static final double WINDOW = 15;
    /** How far a miss jars every bound ring out of phase. */
    public static final double JAR = 0.15;
    /** Strikes the server takes from one bind. */
    public static final int MAX_STRIKES = 600;

    /** One relic's ring: its rank (0 Common to 4 Mythic) and its first element (or null). */
    public record Ring(int rank, String element) {}

    private final int n, duration;
    private final double[] angle, speed, window, phase, decay;
    private final int[] steps, lastHit, period;
    private final int[][] links;
    private int tick, hits, misses, slips;
    private double quality;
    private boolean sealed;

    public AttunementGame(List<Ring> rings, SynergyTable synergies, double widen, long seed) {
        n = Math.max(1, Math.min(Seats.MEMBERS, rings.size()));
        duration = BASE_TICKS + PER_RING * n;
        angle = new double[n];
        speed = new double[n];
        window = new double[n];
        phase = new double[n];
        decay = new double[n];
        steps = new int[n];
        lastHit = new int[n];
        period = new int[n];
        links = new int[n][n];
        SeededRandom r = new SeededRandom(seed).fork("attunement");
        for (int i = 0; i < n; i++) {
            Ring ring = i < rings.size() ? rings.get(i) : new Ring(0, null);
            int rank = Math.max(0, Math.min(4, ring.rank()));
            period[i] = (int) Math.round((76 - 8 * rank) * r.nextDouble(0.85, 1.15));
            speed[i] = 360.0 / period[i] * (i % 2 == 0 ? 1 : -1);
            angle[i] = r.nextDouble(70, 290);
            decay[i] = 1.0 / (period[i] * 2.2);
            lastHit[i] = -10_000;
        }
        for (int i = 0; i < n; i++) {
            double w = 1;
            for (int j = 0; j < n; j++) {
                if (i == j || i >= rings.size() || j >= rings.size()) continue;
                String a = rings.get(i).element(), b = rings.get(j).element();
                int s = a == null || b == null || synergies == null ? 0 : Integer.signum(synergies.score(a, b));
                links[i][j] = s;
                w += 0.12 * s;
            }
            window[i] = WINDOW * Math.max(1, Math.min(2, widen)) * Math.max(0.6, Math.min(1.5, w));
        }
    }

    /** The server's own run of a bind from the client's strikes (each the tick it landed on), to its end. */
    public static AttunementGame replay(List<Ring> rings, SynergyTable synergies, double widen, long seed, List<Integer> strikeTicks) {
        AttunementGame g = new AttunementGame(rings, synergies, widen, seed);
        List<Integer> at = new ArrayList<>(strikeTicks.subList(0, Math.min(MAX_STRIKES, strikeTicks.size())));
        at.sort(null);
        int k = 0;
        while (!g.done()) {
            while (k < at.size() && at.get(k) <= g.tick) {
                if (at.get(k) == g.tick) g.strike();
                k++;
            }
            g.tick();
        }
        return g;
    }

    public int rings() {
        return n;
    }

    public int duration() {
        return duration;
    }

    public int ticks() {
        return tick;
    }

    /** Ring {@code i}'s notch, in degrees from the top, -180..180. */
    public double angle(int i) {
        return wrap(angle[i]);
    }

    /** Where ring {@code i}'s notch will be {@code partial} of a tick from now (for drawing). */
    public double angleAt(int i, float partial) {
        return wrap(angle[i] + (done() ? 0 : speed[i] * partial));
    }

    public double window(int i) {
        return window[i];
    }

    /** Whether ring {@code i}'s notch is in its window now. */
    public boolean open(int i) {
        return Math.abs(angle(i)) <= window[i];
    }

    /** Good strikes on ring {@code i} so far, up to {@link #STEPS} (bound). */
    public int steps(int i) {
        return steps[i];
    }

    public boolean bound(int i) {
        return steps[i] >= STEPS;
    }

    /** A bound ring's phase, 1 just struck to 0 when it slips. */
    public double phase(int i) {
        return bound(i) ? phase[i] : 0;
    }

    /** +1 when rings i and j sing together, -1 when they clash. */
    public int link(int i, int j) {
        return links[i][j];
    }

    public int boundCount() {
        int k = 0;
        for (int i = 0; i < n; i++) if (bound(i)) k++;
        return k;
    }

    public int misses() {
        return misses;
    }

    public int slips() {
        return slips;
    }

    /**
     * A strike now. Returns the rings it landed on (empty for a miss).
     */
    public List<Integer> strike() {
        List<Integer> landed = new ArrayList<>();
        if (done()) return landed;
        for (int i = 0; i < n; i++) {
            if (!open(i) || tick - lastHit[i] < period[i] / 2) continue;
            lastHit[i] = tick;
            landed.add(i);
            hits++;
            quality += 1 - Math.abs(angle(i)) / window[i];
            if (bound(i)) phase[i] = 1;
            else if (++steps[i] >= STEPS) phase[i] = 1;
        }
        if (landed.isEmpty()) {
            misses++;
            for (int i = 0; i < n; i++) if (bound(i)) phase[i] -= JAR;
            slipAny();
        }
        if (boundCount() == n) sealed = true;
        return landed;
    }

    public void tick() {
        if (done()) return;
        for (int i = 0; i < n; i++) {
            angle[i] = wrap(angle[i] + speed[i]);
            if (bound(i)) phase[i] -= decay[i];
        }
        slipAny();
        tick++;
    }

    private void slipAny() {
        for (int i = 0; i < n; i++) {
            if (bound(i) && phase[i] <= 0) {
                steps[i] = STEPS - 1;
                phase[i] = 0;
                slips++;
            }
        }
    }

    /** Every ring bound at once: the emblem is made. */
    public boolean sealed() {
        return sealed;
    }

    public boolean done() {
        return sealed || tick >= duration;
    }

    public double progress() {
        return Math.min(1, tick / (double) duration);
    }

    /** How cleanly the strikes landed, 0..1. */
    public double accuracy() {
        return hits == 0 ? 0 : quality / hits;
    }

    /** The least a perfect bind takes: about three passes of its slowest ring. */
    int least() {
        int most = 0;
        for (int p : period) most = Math.max(most, p);
        return most * STEPS;
    }

    /** 1 for a bind as quick as it can be, falling to 0 at the time limit. */
    public double pace() {
        if (!sealed) return 0;
        int least = least();
        return Math.max(0, Math.min(1, 1 - (tick - least) / (double) Math.max(1, duration - least)));
    }

    /** The score, 0..1: nothing when the bind failed; else mostly accuracy, then pace, less for misses and slips. */
    public double score() {
        if (!sealed) return 0;
        double clean = Math.max(0, 1 - (misses + 2.0 * slips) / (4.0 * n));
        return Math.max(0, Math.min(1, 0.55 * accuracy() + 0.3 * pace() + 0.15 * clean));
    }

    /** The grade the emblem keeps for good (its resonance), or null when the bind failed. */
    public EmblemRules.Grade grade() {
        return sealed ? EmblemRules.Grade.valueOf(StageReport.grade(score())) : null;
    }

    /** The results card. */
    public StageReport report() {
        StageReport.Builder b = StageReport.of(score());
        b.line("attune.bound", boundCount() + "/" + n, sealed ? StageReport.Tone.GOOD : StageReport.Tone.POOR);
        b.line("attune.accuracy", StageReport.pct(accuracy()), StageReport.tone(accuracy(), 0.8, 0.55));
        if (misses > 0) b.line("attune.misses", misses, StageReport.tone(1 - misses / (2.0 * n), 0.75, 0.4));
        if (slips > 0) b.line("attune.slips", slips, StageReport.tone(1 - slips / (1.0 * n), 0.75, 0.4));
        b.line("attune.time", StageReport.pct(progress()), StageReport.Tone.PLAIN);
        return b.build();
    }

    static double wrap(double a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }
}
