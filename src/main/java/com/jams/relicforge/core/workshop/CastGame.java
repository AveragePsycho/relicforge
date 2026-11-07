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
 * <p><b>Pour.</b> The smith tips the kiln: the tilt (0..1, sampled every tick) sets the flow. The mold fills along its
 * own channel ({@link Mold#channel}): where it narrows the pour has to slow. Too slow and the front of the metal skins
 * over (it darkens, and if it goes cold the next metal meets it in a seam: a cold shut, a flaw); too fast and it
 * splashes over the rim (lost metal, a rough edge). The pour's integrity is what's left after both, and an unfilled
 * mold costs most of all. The client sends its tilt samples and the server replays them ({@link #replay}).
 */
public final class CastGame {
    /** Full tilt fills a mold in three seconds. */
    public static final double MAX_FLOW = 1.0 / 60;
    /** A pour that hasn't filled the mold in this long is over. */
    public static final int MAX_TICKS = 400;
    /** Tilt samples are sent as steps of 1/TILT_STEPS. */
    public static final int TILT_STEPS = 20;
    static final double SLOW = 0.45, FAST = 1.6, CHILL = 0.03, WARM = 0.06;
    static final double SHUT_COST = 0.18, SPILL_COST = 6, SHORT_COST = 1.2;

    /** The artifact kind the mold is for, or null for a relic's matrix (relic forging rework). */
    public final ArtifactKind kind;
    /** The mold's outline widths, which set its channel ({@link Mold#channel(double[], double)}). */
    private final double[] profile;
    public final double window;
    private double fill, front = 1, spill, flow;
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

    /** One tick of the pour at {@code tilt} (0..1). */
    public void tick(double tilt) {
        if (done()) return;
        ticks++;
        double t = Math.max(0, Math.min(1, tilt));
        flow = Math.pow(t, 1.5) * MAX_FLOW;
        if (flow > 0) started = true;
        if (!started) return;
        double ideal = Mold.channel(profile, fill) * MAX_FLOW;
        // A trickle lets the front skin over; a steady pour keeps it bright.
        if (flow < ideal * SLOW / window) front -= CHILL;
        else front = Math.min(1, front + WARM);
        if (front <= 0) {
            shuts++;
            front = 0.6;
        }
        double over = ideal * FAST * window;
        if (flow > over) spill += flow - over;
        fill = Math.min(1, fill + Math.min(flow, over));
    }

    public boolean done() {
        return fill >= 1 || ticks >= MAX_TICKS;
    }

    /** How evenly the mold filled, 0..1. */
    public double integrity() {
        double v = 1 - SHUT_COST * shuts - SPILL_COST * spill - SHORT_COST * (1 - fill);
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
                .line("report.relicforge.cast.spill", StageReport.pct(Math.min(1, spill * SPILL_COST)),
                        spill <= 0.005 ? StageReport.Tone.GOOD : StageReport.Tone.FAIR)
                .build();
    }

    // --- the tilt log --------------------------------------------------------------------------------

    /** The tilt samples as text: one letter per tick, 'a' (level) to 'a' + {@link #TILT_STEPS} (full tilt). */
    public static List<String> encode(List<Integer> tilts) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (int v : tilts) {
            b.append((char) ('a' + Math.max(0, Math.min(TILT_STEPS, v))));
            if (b.length() >= 500) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    public static List<Integer> decode(List<String> lines) {
        List<Integer> out = new ArrayList<>();
        for (String s : lines) {
            for (int i = 0; i < s.length() && out.size() < MAX_TICKS; i++) out.add(Math.max(0, Math.min(TILT_STEPS, s.charAt(i) - 'a')));
        }
        return out;
    }

    /** Replays a pour from its tilt samples, as the server does. */
    public static CastGame replay(ArtifactKind kind, double window, List<Integer> tilts) {
        return replay(new CastGame(kind, window), tilts);
    }

    /** Relic forging rework: a matrix's pour, replayed. */
    public static CastGame replayMatrix(String lean, double window, List<Integer> tilts) {
        return replay(matrix(lean, window), tilts);
    }

    private static CastGame replay(CastGame g, List<Integer> tilts) {
        for (int v : tilts) {
            if (g.done()) break;
            g.tick(v / (double) TILT_STEPS);
        }
        // A pour given up on runs out its clock with the kiln level.
        while (!g.done()) g.tick(0);
        return g;
    }
}
