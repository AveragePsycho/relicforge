package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework): the Casting Forge's last two steps, after the bellows has melted the charge
 * ({@link HeatGame} plays the melt as it always has).
 *
 * <p><b>Skim.</b> Dross floats up as {@link #flecks} dark flecks; each one dragged off the melt before the pour raises
 * the purity a little ({@link #purity}).
 *
 * <p><b>Pour.</b> rf792 (Jams 2026-11-09: "more tactile ... rather than holding click"): the smith carries the crucible
 * by its shank over the mold and tips it by hand. Each tick the client sends where the hand is: how far it leans the
 * pot ({@code 0..1}) and where along the bench it holds it ({@link #x}, {@code 0..1}); the pot follows on springs, slower
 * the more metal is in it. The tilt past where the metal reaches the lip sets the flow, and that point climbs as the pot
 * empties, so the smith tips further and further as the pour goes on. A sudden lean sloshes out a surge. The stream
 * leaves the lip (which swings out as the pot tips) and throws further the harder it runs, so it has to be kept landing
 * in the mold's pour cup ({@link #CUP}) by sliding the pot back as it tips: metal that misses the cup splashes on the
 * flask and is lost. The mold fills along its own channel ({@link Mold#channel}): where it narrows the pour has to slow.
 * Too slow and the front of the metal skins over (it darkens, and if it goes cold the next metal meets it in a seam: a
 * cold shut, a flaw); too fast and it brims over the cup (lost metal, a rough edge). A pot run dry leaves the mold short.
 * The pour's integrity is what's left after all that. The server replays the hand's samples ({@link #replay}).
 */
public final class CastGame {
    /** Full tilt fills a mold in three seconds. */
    public static final double MAX_FLOW = 1.0 / 60;
    /** A pour that hasn't filled the mold in this long is over. */
    public static final int MAX_TICKS = 400;
    /** Tilt samples are sent as steps of 1/TILT_STEPS. */
    public static final int TILT_STEPS = 20;
    /** Hand positions along the bench are sent as steps of 1/X_STEPS. */
    public static final int X_STEPS = 40;
    static final double SLOW = 0.45, FAST = 1.6, CHILL = 0.03, WARM = 0.06;
    static final double SHUT_COST = 0.18, SPILL_COST = 6, SHORT_COST = 1.2, MISS_COST = 1.5;
    /** Where the pour cup stands along the bench, and its half-width (times the accessibility window). */
    public static final double CUP = 0.62, CUP_HALF = 0.045;
    /** How far the lip swings out from the hand at full tilt, and how far a full-flow stream throws past it. */
    public static final double LIP = 0.18, THROW = 0.06;
    /** The crucible holds a little more than the mold takes. */
    public static final double CHARGE = 1.12;
    /** How hard a sudden lean sloshes out a surge. */
    static final double SLOSH = 0.5;

    /** The artifact kind the mold is for, or null for a relic's matrix (relic forging rework). */
    public final ArtifactKind kind;
    /** The mold's outline widths, which set its channel ({@link Mold#channel(double[], double)}). */
    private final double[] profile;
    public final double window;
    private double fill, front = 1, spill, flow, missed, metal = CHARGE;
    /** The pot as it hangs in the hand: its lean and place along the bench, and how fast each is moving. */
    private double tilt, tiltVel, x = 0.75, xVel, landing = 0.75;
    private int shuts, ticks;
    private boolean started;

    public CastGame(ArtifactKind kind, double window) {
        this(kind, Mold.profile(kind), window);
    }

    /** Relic forging rework: a pour into a relic's matrix, along its lean's channel ({@link Matrix#profile}). */
    public static CastGame matrix(String lean, double window) {
        return new CastGame(null, Matrix.profile(lean), window);
    }

    private CastGame(ArtifactKind kind, double[] profile, double window) {
        this.kind = kind;
        this.profile = profile;
        this.window = Math.max(0.5, window);
    }

    /** How many dross flecks rise on this melt (four to seven, seeded). */
    public static int flecks(long seed) {
        return 4 + new SeededRandom(seed).fork("dross").nextInt(4);
    }

    /** The purity the melt carries into the pour: the bellows' purity, with an unskimmed melt losing up to 15%. */
    public static double purity(double melt, int skimmed, int flecks) {
        double share = flecks <= 0 ? 1 : Math.max(0, Math.min(1, skimmed / (double) flecks));
        return Math.max(0, Math.min(1, melt * (0.85 + 0.15 * share)));
    }

    /**
     * One tick of a steady hand: leaning toward {@code tilt} and holding the pot where its stream lands in the cup (the
     * guide's demo and the tests pour this way).
     */
    public void tick(double tilt) {
        tick(tilt, steady(tilt));
    }

    /** Where to hold the pot so a stream at {@code tilt} lands in the middle of the cup. */
    public double steady(double tilt) {
        double t = Math.max(0, Math.min(1, tilt));
        return CUP - LIP * t - THROW * runAt(t, 0) / MAX_FLOW;
    }

    /** One tick of the pour: the hand leans the pot toward {@code handTilt} (0..1) and holds it at {@code handX} (0..1). */
    public void tick(double handTilt, double handX) {
        if (done()) return;
        ticks++;
        double want = Math.max(0, Math.min(1, handTilt)), at = Math.max(0, Math.min(1, handX));
        // A full pot is heavy: it comes round slowly and overshoots less readily.
        double load = metal / CHARGE;
        double k = 0.16 - 0.07 * load;
        double before = tilt;
        tiltVel += (want - tilt) * k - tiltVel * 0.32;
        tilt = Math.max(0, Math.min(1, tilt + tiltVel));
        if (tilt <= 0 || tilt >= 1) tiltVel = 0;
        xVel += (at - x) * (0.22 - 0.08 * load) - xVel * 0.38;
        x = Math.max(0, Math.min(1, x + xVel));
        flow = runAt(tilt, Math.max(0, tilt - before));
        flow = Math.min(flow, metal);
        metal -= flow;
        landing = x + LIP * tilt + THROW * flow / MAX_FLOW;
        if (flow > 0) started = true;
        if (!started) return;
        double ideal = Mold.channel(profile, fill) * MAX_FLOW;
        // How much of the stream goes into the cup: all of it inside, none past its rim.
        double off = Math.abs(landing - CUP) / (CUP_HALF * window);
        double in = off <= 1 ? 1 : off >= 1.5 ? 0 : (1.5 - off) / 0.5;
        missed += flow * (1 - in);
        double into = flow * in;
        // A trickle lets the front skin over; a steady pour keeps it bright.
        if (into < ideal * SLOW / window) front -= CHILL;
        else front = Math.min(1, front + WARM);
        if (front <= 0) {
            shuts++;
            front = 0.6;
        }
        double over = ideal * FAST * window;
        if (into > over) spill += into - over;
        fill = Math.min(1, fill + Math.min(into, over));
    }

    /** The lean that pours {@code run} (a flow) steadily from the pot as full as it is now. */
    public double tiltFor(double run) {
        double reach = 0.12 + 0.5 * (1 - metal / CHARGE);
        double past = Math.pow(Math.max(0, run) / MAX_FLOW, 2 / 3.0) / 2;
        return Math.min(1, reach + past * (1 - reach));
    }

    /**
     * The flow a pot leaned to {@code tilt} pours, with {@code lean} how far it tipped this tick (a sudden lean sloshes
     * out a surge). The metal reaches the lip at a lean that climbs as the pot empties.
     */
    private double runAt(double tilt, double lean) {
        double reach = 0.12 + 0.5 * (1 - metal / CHARGE);
        double past = Math.max(0, tilt - reach) / (1 - reach);
        double run = MAX_FLOW * Math.pow(Math.min(1.5, past * 2), 1.5);
        if (past > 0 || tilt > reach - 0.08) run += MAX_FLOW * SLOSH * lean * 20 * (metal / CHARGE);
        return run;
    }

    public boolean done() {
        return fill >= 1 || ticks >= MAX_TICKS || started && metal <= 1e-6;
    }

    /** How evenly the mold filled, 0..1. */
    public double integrity() {
        double v = 1 - SHUT_COST * shuts - SPILL_COST * spill - MISS_COST * missed - SHORT_COST * (1 - fill);
        return Math.max(0, Math.min(1, v));
    }

    public double fill() {
        return fill;
    }

    /** The metal front's heat, 0..1: it dulls as it skins over. */
    public double front() {
        return front;
    }

    public double flow() {
        return flow;
    }

    /** The flow the mold wants where the front is now (the client draws the stream against it, never as a number). */
    public double ideal() {
        return Mold.channel(profile, fill) * MAX_FLOW;
    }

    /** The pot's lean, 0..1. */
    public double tilt() {
        return tilt;
    }

    /** Where the pot is held along the bench, 0..1 (its lip is {@link #LIP} times the lean further on). */
    public double x() {
        return x;
    }

    /** Where the stream lands along the bench, 0..1. */
    public double landing() {
        return landing;
    }

    /** The cup's half-width along the bench, with the accessibility window. */
    public double cupHalf() {
        return CUP_HALF * window;
    }

    /** Metal still in the pot, as a share of what it was charged with. */
    public double metal() {
        return metal / CHARGE;
    }

    /** Metal that missed the cup and splashed on the flask, in molds' worth. */
    public double missed() {
        return missed;
    }

    public int shuts() {
        return shuts;
    }

    public double spill() {
        return spill;
    }

    public int ticks() {
        return ticks;
    }

    public StageReport report(double purity) {
        double score = integrity();
        return StageReport.of((purity + score) / 2)
                .line("report.relicforge.cast.purity", StageReport.pct(purity), StageReport.tone(purity, 0.85, 0.6))
                .line("report.relicforge.cast.integrity", StageReport.pct(score), StageReport.tone(score, 0.85, 0.6))
                .line("report.relicforge.cast.shuts", shuts, shuts == 0 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
                .line("report.relicforge.cast.spill", StageReport.pct(Math.min(1, spill * SPILL_COST + missed * MISS_COST)),
                        spill + missed <= 0.005 ? StageReport.Tone.GOOD : StageReport.Tone.FAIR)
                .build();
    }

    // --- the hand's log --------------------------------------------------------------------------------

    /**
     * The hand's samples as text: two letters per tick, the lean ('a' level to 'a' + {@link #TILT_STEPS}) then the place
     * along the bench ('a' to 'a' + {@link #X_STEPS}). Each sample is {@code {tilt step, x step}}.
     */
    public static List<String> encode(List<int[]> hand) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (int[] v : hand) {
            b.append((char) ('a' + Math.max(0, Math.min(TILT_STEPS, v[0]))));
            b.append((char) ('a' + Math.max(0, Math.min(X_STEPS, v[1]))));
            if (b.length() >= 500) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    public static List<int[]> decode(List<String> lines) {
        List<int[]> out = new ArrayList<>();
        for (String s : lines) {
            for (int i = 0; i + 1 < s.length() && out.size() < MAX_TICKS; i += 2) {
                out.add(new int[] {Math.max(0, Math.min(TILT_STEPS, s.charAt(i) - 'a')), Math.max(0, Math.min(X_STEPS, s.charAt(i + 1) - 'a'))});
            }
        }
        return out;
    }

    /** Replays a pour from the hand's samples, as the server does. */
    public static CastGame replay(ArtifactKind kind, double window, List<int[]> hand) {
        return replay(new CastGame(kind, window), hand);
    }

    /** Relic forging rework: a matrix's pour, replayed. */
    public static CastGame replayMatrix(String lean, double window, List<int[]> hand) {
        return replay(matrix(lean, window), hand);
    }

    private static CastGame replay(CastGame g, List<int[]> hand) {
        double lastX = g.x;
        for (int[] v : hand) {
            if (g.done()) break;
            lastX = v[1] / (double) X_STEPS;
            g.tick(v[0] / (double) TILT_STEPS, lastX);
        }
        // A pour given up on runs out its clock with the pot set level where it was.
        while (!g.done()) g.tick(0, lastX);
        return g;
    }
}
