package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * The Resonance Altar. One ring per element of the work, each with a notch that should point up
 * (angle 0). The player turns one ring at a time. Rings whose elements clash (a negative pair in
 * the synergy table, like fire and ice) push each other out of line; a pair that synergises and
 * is lined up together holds steady, at half the drift.
 *
 * Stability is how well the rings are lined up when the player seals the altar (or time runs out),
 * plus a little for each lined-up synergy pair. While clashing rings sit out of line, strain
 * builds; full strain collapses the altar and shatters the work. Lined up, strain hardly moves,
 * so collapses are rare.
 *
 * <p>The rings are coupled (rf191): turning one drags each ring it sings with a fifth as far the same
 * way, and pushes each ring it clashes with a fifth as far the other way, so the order they're set in
 * matters. Each ring hums a note of a chord ({@link #pitch}), in tune when it's lined up.
 *
 * <p>rf516, twists ({@link #twist}): a tuning fork (one ring rings gold; keep it true) or a tremor (after a shiver of
 * {@link #TELL} ticks every ring is knocked askew; set them back in time). The altar won't seal while one is open.
 */
public final class ResonanceGame {
    public static final int DURATION = 400;
    static final double DRIFT = 0.35;
    static final double STRAIN = 0.0025;
    /** How far a turn drags a coupled ring, as a share of the turn. */
    public static final double COUPLING = 0.2;
    /** The chord the rings hum when lined up: root, third, fifth, octave, tenth. */
    private static final double[] CHORD = {1, 1.26, 1.5, 2, 2.52};

    public final List<String> elements;
    public double tolerance;
    private final double[] angle, drift;
    private final int[][] score;
    private int tick;
    private double strain, peakStrain;
    private boolean sealed, collapsed;
    private final long seed;
    private TwistRun twist = TwistRun.none();
    /** rf516: the shiver before a tremor, a tuning fork's ring and run, and a tremor's time to set the rings back. */
    public static final int TELL = 20, FORK_TICKS = 100, TREMOR_TICKS = 80;
    private int forkRing;

    public ResonanceGame(List<String> elements, SynergyTable synergies, double window, long seed) {
        this.elements = List.copyOf(elements);
        this.seed = seed;
        int n = elements.size();
        this.tolerance = Math.min(60, 22 * window);
        this.angle = new double[n];
        this.drift = new double[n];
        this.score = new int[n][n];
        SeededRandom r = new SeededRandom(seed).fork("rings");
        for (int i = 0; i < n; i++) {
            angle[i] = r.nextDouble(50, 170) * (r.chance(0.5) ? 1 : -1);
            for (int j = 0; j < n; j++) score[i][j] = i == j ? 0 : synergies.score(elements.get(i), elements.get(j));
        }
        for (int i = 0; i < n; i++) {
            int push = 0;
            for (int j = 0; j < n; j++) push += Math.max(0, -score[i][j]);
            drift[i] = DRIFT * push * (r.chance(0.5) ? 1 : -1);
        }
    }

    /**
     * rf516: sets the twist (before the first tick). It comes 2.5 to 5.5 seconds in: a tuning fork wants its ring
     * at least 80% true for 60 of its 100 ticks; a tremor wants the rings back to 75% within four seconds.
     */
    public ResonanceGame twist(Twist t) {
        if (t == null || !t.any() || tick > 0) return this;
        int start = t.startTick(seed, 50, 110);
        twist = switch (t) {
            case TUNING_FORK -> new TwistRun(t, start, FORK_TICKS, 60);
            case TREMOR -> new TwistRun(t, start, TREMOR_TICKS, 1);
            default -> new TwistRun(t, start, 1, 1);
        };
        forkRing = t.pick(seed, angle.length);
        return this;
    }

    /** Relic forging rework (R6 A): an unsteadied ring's own wander, degrees a tick, even with nothing clashing. */
    public static final double WANDER = 0.12;
    /** How much a steadied ring's drift is held back, and how much harder an unsteadied one's runs. */
    public static final double STEADY = 0.6, UNSTEADY = 1.4;

    /**
     * Relic forging rework (R6 A): the Attunement Circle's standing stones (before the first tick). Each stone steadies
     * one ring, leading element first; a ring without one wanders and drifts harder. Missing stones never stop the work.
     * Negative leaves the altar as it always played (practice, alchemy brews).
     */
    public ResonanceGame steady(int stones) {
        if (stones < 0 || tick > 0) return this;
        for (int i = 0; i < drift.length; i++) {
            if (i < stones) drift[i] *= STEADY;
            else drift[i] = drift[i] * UNSTEADY + (drift[i] < 0 ? -WANDER : WANDER);
        }
        return this;
    }

    /** The Attunement Circle as built: how much a flagstone widens the rings' tolerance, a candle slows the strain, and
     *  an amethyst raises both what a lined-up synergy is worth and how hard clashing rings push. */
    public static final double FLOOR = 0.02, CANDLE = 0.12, SING = 0.5, CLASH = 0.15;
    private double strainRate = 1, sing = 1;

    /**
     * Expandable stations: the circle's body and parts (before the first tick). Each Circle Flagstone under the altar
     * forgives the rings a little more; candles steady it (strain builds slower); amethyst makes it sing and clash
     * louder (synergies held are worth more, clashing rings drift harder). A bare altar plays as it always did.
     */
    public ResonanceGame circle(Rig rig) {
        if (rig == null || tick > 0) return this;
        tolerance = Math.min(60, tolerance * (1 + FLOOR * Math.max(0, rig.size() - 1)));
        strainRate = Math.max(0.4, 1 - CANDLE * rig.count("candles"));
        int amethyst = rig.count("amethyst");
        sing = 1 + SING * amethyst;
        for (int i = 0; i < drift.length; i++) drift[i] *= 1 + CLASH * amethyst;
        return this;
    }

    public TwistRun twistRun() {
        return twist;
    }

    /** rf516: the ring a tuning fork rings, or -1 while none does. */
    public int forkRing() {
        return twist.twist == Twist.TUNING_FORK && twist.during(tick) && twist.open() ? forkRing : -1;
    }

    /** rf516: ticks until a tremor lands (the rings shiver), or -1 if none is coming within {@link #TELL}. */
    public int tremorIn() {
        if (twist.twist != Twist.TREMOR) return -1;
        int in = twist.start - tick;
        return in >= 0 && in <= TELL ? in : -1;
    }

    /** rf516: whether a twist still has to play out (the altar won't seal until it has). */
    public boolean twistPending() {
        return twist.any() && twist.open();
    }

    public int rings() {
        return angle.length;
    }

    public double angle(int ring) {
        return angle[ring];
    }

    public void turn(int ring, double degrees) {
        if (done() || ring < 0 || ring >= angle.length) return;
        angle[ring] = wrap(angle[ring] + degrees);
        for (int j = 0; j < angle.length; j++) {
            if (j == ring || score[ring][j] == 0) continue;
            angle[j] = wrap(angle[j] + Math.signum(score[ring][j]) * COUPLING * degrees);
        }
    }

    /**
     * The note ring {@code ring} hums, as a sound pitch: its note of the chord, sharp or flat as far as it's out of
     * line (a quarter tone at the tolerance, up to a whole tone).
     */
    public double pitch(int ring) {
        double base = 0.6 * CHORD[Math.min(ring, CHORD.length - 1)];
        double off = Math.max(-1, Math.min(1, angle[ring] / Math.max(1, tolerance * 4)));
        return base * Math.pow(2, off * 2 / 12.0);
    }

    public void tick() {
        if (done()) return;
        if (twist.twist == Twist.TREMOR && tick == twist.start) {
            SeededRandom r = new SeededRandom(seed).fork("tremor");
            for (int i = 0; i < angle.length; i++) angle[i] = wrap(angle[i] + r.nextDouble(25, 40) * (r.chance(0.5) ? 1 : -1));
        }
        for (int i = 0; i < angle.length; i++) {
            double d = drift[i];
            if (d != 0 && heldBySynergy(i)) d *= 0.5;
            angle[i] = wrap(angle[i] + d);
        }
        double pressure = 0;
        for (int i = 0; i < angle.length; i++)
            for (int j = i + 1; j < angle.length; j++)
                pressure += Math.max(0, -score[i][j]);
        strain += STRAIN * strainRate * pressure * (1 - meanAlignment());
        peakStrain = Math.max(peakStrain, strain);
        if (strain >= 1) collapsed = true;
        if (twist.during(tick)) twist.count(twist.twist == Twist.TUNING_FORK ? alignment(forkRing) >= 0.8 : meanAlignment() >= 0.75);
        tick++;
        if (done()) twist.finish();
    }

    private boolean heldBySynergy(int i) {
        if (alignment(i) < 0.5) return false;
        for (int j = 0; j < angle.length; j++) if (score[i][j] > 0 && alignment(j) >= 0.5) return true;
        return false;
    }

    /** 1 with the notch straight up, falling to 0 at the tolerance. */
    public double alignment(int ring) {
        return Math.max(0, 1 - Math.abs(angle[ring]) / tolerance);
    }

    public double meanAlignment() {
        if (angle.length == 0) return 1;
        double sum = 0;
        for (int i = 0; i < angle.length; i++) sum += alignment(i);
        return sum / angle.length;
    }

    /** Synergy pairs both lined up (each at least half aligned). */
    public int synergies() {
        int n = 0;
        for (int i = 0; i < angle.length; i++)
            for (int j = i + 1; j < angle.length; j++)
                if (score[i][j] > 0 && alignment(i) >= 0.5 && alignment(j) >= 0.5) n++;
        return n;
    }

    /** Whether rings i and j clash (they push each other). */
    public boolean clashes(int i, int j) {
        return score[i][j] < 0;
    }

    public boolean synergise(int i, int j) {
        return score[i][j] > 0;
    }

    public void seal() {
        if (twistPending()) return;
        sealed = true;
    }

    public boolean done() {
        return sealed || collapsed || tick >= DURATION;
    }

    public boolean collapsed() {
        return collapsed;
    }

    public double strain() {
        return Math.min(1, strain);
    }

    public double progress() {
        return tick / (double) DURATION;
    }

    public double stability() {
        return twist.apply(Math.min(1, meanAlignment() + 0.05 * sing * synergies()));
    }

    /** The results card: how well the rings lined up, synergies held, the worst of the strain. */
    public StageReport report() {
        StageReport.Builder b = StageReport.of(collapsed ? 0 : stability());
        b.line("altar.aligned", StageReport.pct(meanAlignment()), StageReport.tone(meanAlignment(), 0.85, 0.6));
        int pairs = synergyPairs().size();
        if (pairs > 0) b.line("altar.synergies", synergies() + "/" + pairs, StageReport.tone(synergies() / (double) pairs, 0.99, 0.5));
        if (peakStrain > 0.05) b.line("altar.strain", StageReport.pct(Math.min(1, peakStrain)), StageReport.tone(1 - peakStrain, 0.7, 0.4));
        b.line("altar.time", StageReport.pct(progress()), StageReport.Tone.PLAIN);
        twist.report(b);
        return b.build();
    }

    static double wrap(double a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    /** Pairs of ring indexes that synergise, for drawing links between them. */
    public List<int[]> synergyPairs() {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < angle.length; i++)
            for (int j = i + 1; j < angle.length; j++)
                if (score[i][j] > 0) out.add(new int[]{i, j});
        return out;
    }
}
