package com.jams.relicforge.core.workshop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Quench Trough: an interrupted quench. The smith holds the work in the trough and lifts it
 * out, as often as they like. In the trough the skin cools fast while the core lags behind; out of
 * it the core's heat soaks back into the skin and the gap closes. When the gap opens wider than the
 * medium tolerates, the work strains, and strain is brittleness.
 *
 * <p>Hardness comes from how fast the core falls through the hardening band ({@link #BAND_TOP} down
 * to {@link #BAND_BOTTOM}), against a plunge held all the way. Holding it under is hardest and
 * strains it most; dawdling in the air is sound but soft. The craft is pulsing: dip, lift as the
 * gap reaches the line, dip again as it closes. The score is how close the smith got to that
 * ({@link #par}, a smith who always lifts at the line) with how little strain, within a window
 * the tier widens. The quench ends when the core leaves the band. Still out of it after
 * {@link #MAX_TICKS} the work drops into the trough on its own and stays there.
 *
 * <p>Everything is plain arithmetic per tick, so the server replays the smith's dips
 * ({@link #replay}) and gets exactly what the client showed.
 *
 * <p>rf516, twists ({@link #twist}), replayed with the dips: a golden draw (ride the gap between {@link #DRAW_LOW} of the
 * line and the line for half its run) or a cold snap (the bath bites {@link #COLD} times harder; come through it with
 * no more than {@link #COLD_STRAIN} strain).
 */
public final class QuenchGame {
    public static final double BAND_TOP = 0.5, BAND_BOTTOM = 0.2;
    /** After thirty seconds the tongs give out: the work drops into the trough and stays there. */
    public static final int MAX_TICKS = 600;
    /** How many dips and lifts the server takes. */
    public static final int MAX_TOGGLES = 256;
    static final double BATH = 0.05, DIP = 0.05, AIR = 0.004, CONDUCT = 0.025, SKIN = 1.5, STRAIN = 0.05;
    /** Par lifts at the line and dips again once the gap has eased back to this much of it. */
    public static final double EASE = 0.7;

    public final Medium medium;
    public final double window;
    private final double start;
    private double skin, core, strain;
    private boolean dipped;
    private int tick, bandTicks;
    private double bandFrom = -1;
    private final List<Integer> toggles = new ArrayList<>();
    private TwistRun twist = TwistRun.none();
    private double strainAtSnap;
    /** rf516: a twist's run, the golden draw's floor (a share of the line), the cold snap's bite and the strain it allows. */
    public static final int TWIST_TICKS = 60;
    public static final double DRAW_LOW = 0.6, COLD = 1.8, COLD_STRAIN = 0.015;

    public QuenchGame(Medium medium, double heat, double window) {
        this.medium = medium;
        this.start = clamp(heat);
        this.skin = start;
        this.core = start;
        this.window = window(window);
    }

    /** rf516: sets the twist (before the first tick), coming 1.25 to 3 seconds into the quench. */
    public QuenchGame twist(Twist t, long seed) {
        if (t == null || !t.any() || tick > 0) return this;
        int start = t.startTick(seed, 25, 60);
        twist = switch (t) {
            case GOLDEN_DRAW -> new TwistRun(t, start, TWIST_TICKS, TWIST_TICKS / 2);
            case COLD_SNAP -> new TwistRun(t, start, TWIST_TICKS, TWIST_TICKS);
            default -> new TwistRun(t, start, 1, 1);
        };
        return this;
    }

    public TwistRun twistRun() {
        return twist;
    }

    /** rf516: whether the bath has turned icy. */
    public boolean coldSnap() {
        return twist.twist == Twist.COLD_SNAP && twist.during(tick) && twist.open();
    }

    /** rf516: whether the golden draw shows on the gap gauge. */
    public boolean goldenDraw() {
        return twist.twist == Twist.GOLDEN_DRAW && twist.during(tick) && twist.open();
    }

    /** rf516: the gap riding in the golden draw, under the line but not far under. */
    public boolean inDraw() {
        double k = gap() / Math.max(1e-6, line());
        return k >= DRAW_LOW && k <= 1;
    }

    /** Dips the work (true) or lifts it out (false), from the next tick. Once it has fallen in, it stays. */
    public void dip(boolean in) {
        if (done() || tick >= MAX_TICKS || in == dipped || toggles.size() >= MAX_TOGGLES) return;
        dipped = in;
        toggles.add(tick);
    }

    public void tick() {
        if (done()) return;
        if (tick >= MAX_TICKS) dipped = true;
        boolean live = twist.during(tick);
        if (live && twist.twist == Twist.COLD_SNAP && tick == twist.start) strainAtSnap = strain;
        double bite = live && twist.twist == Twist.COLD_SNAP ? COLD : 1;
        if (dipped) skin -= DIP * medium.rate * bite * (skin - BATH);
        else skin -= AIR * (skin - BATH);
        double q = CONDUCT * (core - skin);
        core -= q;
        skin += q * SKIN;
        strain += Math.max(0, gap() - line()) * STRAIN;
        if (live) {
            if (twist.twist == Twist.COLD_SNAP) {
                if (strain - strainAtSnap > COLD_STRAIN) twist.lose();
                else twist.count(true);
            } else {
                twist.count(inDraw());
            }
        }
        tick++;
        if (bandFrom < 0 && core <= BAND_TOP) bandFrom = Math.min(start, BAND_TOP);
        if (bandFrom >= 0) bandTicks++;
        if (done()) {
            // Out of the band mid cold snap with the strain still in hand: it was weathered.
            if (twist.twist == Twist.COLD_SNAP && twist.state() == TwistRun.State.LIVE) twist.win();
            twist.finish();
        }
    }

    public boolean done() {
        return core <= BAND_BOTTOM;
    }

    public boolean dipped() {
        return dipped;
    }

    public double skin() {
        return skin;
    }

    public double core() {
        return core;
    }

    /** How far the skin has run ahead of the core. */
    public double gap() {
        return core - skin;
    }

    /** How wide the gap may open before the work strains: the medium's tolerance, narrowing as the work cools. */
    public double line() {
        return medium.tolerance * (0.4 + core);
    }

    public double strain() {
        return strain;
    }

    public int ticks() {
        return tick;
    }

    /** The tick of every dip and lift, in order: what the client sends back. */
    public List<Integer> toggles() {
        return Collections.unmodifiableList(toggles);
    }

    /** 0..1: how fast the core has fallen through the band so far, against a plunge held throughout. */
    public double speed() {
        if (bandFrom < 0 || bandTicks == 0) return 0;
        double fell = bandFrom - Math.max(core, BAND_BOTTOM);
        if (fell <= 0) return 0;
        double fastest = fastest(medium, bandFrom);
        return clamp((fell / bandTicks) / fastest);
    }

    public double hardness() {
        return hardness(medium, speed());
    }

    public double brittleness() {
        return brittleness(medium, strain);
    }

    /** 0..1: how near par the speed came, less the strain, within the window. */
    public double score() {
        return score(window);
    }

    /** The score within another window (the server checks the client's accessibility widening against it). */
    public double score(double window) {
        double shortfall = Math.max(0, par(medium, start) - speed());
        return twist.apply(clamp(1 - (shortfall + 1.2 * strain) / window));
    }

    /** The results card: hardness against par, the strain taken, how many dips. */
    public StageReport report() {
        StageReport.Builder b = StageReport.of(score());
        double par = par(medium, start);
        b.line("quench.speed", StageReport.pct(speed()) + " / " + StageReport.pct(par), StageReport.tone(speed() / Math.max(1e-6, par), 0.95, 0.8));
        b.line("quench.hardness", StageReport.pct(hardness()), StageReport.Tone.PLAIN);
        b.line("quench.strain", StageReport.pct(brittleness()), brittleness() >= 0.5 ? StageReport.Tone.POOR
                : brittleness() >= 0.25 ? StageReport.Tone.FAIR : StageReport.Tone.GOOD);
        b.line("quench.dips", (toggles.size() + 1) / 2, StageReport.Tone.PLAIN);
        twist.report(b);
        return b.build();
    }

    /** The score window for a station's window. */
    public static double window(double stationWindow) {
        return Math.min(0.6, 0.3 * stationWindow);
    }

    public static double hardness(Medium m, double speed) {
        return clamp((0.4 + 0.65 * speed) * m.hardness);
    }

    public static double brittleness(Medium m, double strain) {
        double b = m.brittleness + strain;
        // Oil's slow draw keeps the work sound until it has really been forced.
        return clamp(m == Medium.OIL ? Math.max(0, strain - 0.1) : b);
    }

    /** Plays a quench back from its dips and lifts. */
    public static QuenchGame replay(Medium m, double heat, double window, List<Integer> toggles) {
        return replay(m, heat, window, toggles, Twist.NONE, 0);
    }

    /** rf516: plays a quench back with its twist. */
    public static QuenchGame replay(Medium m, double heat, double window, List<Integer> toggles, Twist twist, long seed) {
        QuenchGame g = new QuenchGame(m, heat, window).twist(twist, seed);
        int next = 0;
        int n = Math.min(toggles.size(), MAX_TOGGLES);
        while (!g.done()) {
            while (next < n && toggles.get(next) <= g.tick) {
                g.dip(!g.dipped);
                next++;
            }
            g.tick();
        }
        return g;
    }

    /** The band's average fall per tick with the work held under from the start. */
    static double fastest(Medium m, double from) {
        QuenchGame g = new QuenchGame(m, from, 1);
        g.dip(true);
        while (!g.done()) g.tick();
        return (from - Math.max(g.core, BAND_BOTTOM)) / Math.max(1, g.bandTicks);
    }

    /** The speed a smith reaches who dips while the gap is under the line and lifts as it reaches it. */
    public static double par(Medium m, double heat) {
        QuenchGame g = new QuenchGame(m, heat, 1);
        while (!g.done()) {
            g.dip(g.dipped ? g.gap() < g.line() : g.gap() < g.line() * EASE);
            g.tick();
        }
        return g.speed();
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
