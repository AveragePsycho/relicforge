package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * Forging rework step 4: the Wire Bench. A rod is drawn through a plate of dies, each finer than the last, onto the drum.
 *
 * <ul>
 *   <li><b>Pull.</b> Holding the crank raises the tension; the wire only moves once it bites ({@link #BITE}) and moves
 *       fastest just short of the snap. Past {@link #SNAP} it snaps: that die's run is lost back to its last third.</li>
 *   <li><b>Hardening.</b> Every die drawn work-hardens the wire, so the tension climbs faster through the next. From
 *       level 3 the annealing furnace softens it again (it costs a moment's heat, {@link #ANNEAL_TICKS}).</li>
 *   <li><b>Flaws.</b> Each die's run has a seeded flaw or two where the wire catches and the tension jumps; the wire
 *       darkens just before one.</li>
 * </ul>
 *
 * Quality is how evenly the tension was held in the sweet band while the wire moved, less a share for each snap. The
 * gauge (how fine it was drawn) comes from how many dies the plate has: {@link #dies} by level. Every tick's input is one
 * character ({@link #encode}); the server replays it ({@link #replay}).
 *
 * <p>Expandable stations (E8): the bench as built is a {@link Drawbench}. Its run's length sets the spools a draw gives
 * (and past three, a flaw more a die); draw plates add dies; an annealing furnace allows the anneal; a tallow pot halves
 * a flaw's jolt but tension eases off slower; a ratchet holds the tension when let go, but a snap loses the whole die.
 */
public final class WireGame {
    public static final int MAX_TICKS = 900, ANNEAL_TICKS = 20;
    public static final double BITE = 0.35, SWEET_LO = 0.55, SWEET_HI = 0.85, SNAP = 1.0, LENGTH = 1.0;

    /** Expandable stations (E8): the Wire Bench as built. {@code run} is the body's length (1 to 5), {@code plates} the extra draw plates (0 to 2). */
    public record Drawbench(int run, int plates, boolean furnace, boolean tallow, boolean ratchet) {
        /** A bench on its level (before stations were built out): its dies and the anneal from level 3. */
        public static Drawbench level(int level) {
            return new Drawbench(1, WireGame.dies(level) - 3, level >= 3, false, false);
        }

        public static Drawbench of(Rig rig, int level) {
            if (rig == null || rig.station().isEmpty()) return level(level);
            return new Drawbench(rig.size(), Math.min(2, rig.count("draw_plate")), rig.has("annealing_furnace"), rig.has("tallow_pot"),
                    rig.has("ratchet"));
        }

        public int dies() {
            return 3 + Math.max(0, Math.min(2, plates));
        }

        /** Spools a finished draw gives: one, two from a run of 4, three from 5. */
        public int spools() {
            return run >= 5 ? 3 : run >= 4 ? 2 : 1;
        }

        /** Extra flaws on each die's run: one past a run of 3. */
        public int extraFlaws() {
            return run >= 4 ? 1 : 0;
        }

        /** How far a flaw jolts the tension. */
        public double jolt() {
            return tallow ? 0.11 : 0.22;
        }

        /** How fast tension eases when the crank is let go. */
        public double ease() {
            return ratchet ? 0 : tallow ? 0.03 : 0.06;
        }
    }

    public final int level, dies;
    public final double window;
    public final Drawbench bench;
    private final double[][] flaws;
    private int die, ticks, snaps, annealing, moving;
    private double drawn, tension, hardness, even;
    private final StringBuilder log = new StringBuilder();

    /** The dies a plate has at a bench of this level: three, a fourth from level 2, a fifth from level 4. */
    public static int dies(int level) {
        return 3 + (level >= 2 ? 1 : 0) + (level >= 4 ? 1 : 0);
    }

    public WireGame(long seed, int level, double window) {
        this(seed, level, window, null);
    }

    public WireGame(long seed, int level, double window, Drawbench bench) {
        this.level = Math.max(1, level);
        this.window = Math.max(0.5, window);
        this.bench = bench == null ? Drawbench.level(this.level) : bench;
        this.dies = this.bench.dies();
        SeededRandom r = new SeededRandom(seed).fork("wire");
        flaws = new double[dies][];
        for (int d = 0; d < dies; d++) {
            int n = 1 + (r.chance(0.5) ? 1 : 0) + this.bench.extraFlaws();
            flaws[d] = new double[n];
            for (int k = 0; k < n; k++) flaws[d][k] = 0.2 + 0.65 * r.nextDouble();
        }
    }

    /** rf799: the crank's turning is sent in {@link #FORCE_STEPS} steps; a steady hold of old is step {@link #STEADY}. */
    public static final int FORCE_STEPS = 7, STEADY = 5;

    /** A plain hold on the crank (the keyboard's, and how it always played): a steady turn or none. */
    public void tick(boolean pull, boolean anneal) {
        tick(pull ? STEADY : 0, anneal);
    }

    /**
     * rf799: one tick with the crank turned at {@code force} (0 let go, to {@link #FORCE_STEPS} as fast as it goes): the
     * faster it's turned the faster the tension climbs, and only letting go eases it.
     */
    public void tick(int force, boolean anneal) {
        if (done()) return;
        force = Math.max(0, Math.min(FORCE_STEPS, force));
        boolean pull = force > 0;
        ticks++;
        log.append((char) ('a' + force + (anneal ? 8 : 0)));
        if (annealing > 0) {
            annealing--;
            tension *= 0.8;
            if (annealing == 0) hardness = 0;
            return;
        }
        if (anneal && bench.furnace() && hardness > 0) {
            annealing = ANNEAL_TICKS;
            return;
        }
        double climb = 0.03 * (1 + 0.45 * hardness) / Math.sqrt(window);
        if (pull) tension += climb * force / STEADY;
        else tension = Math.max(0, tension - bench.ease());
        if (tension >= BITE) {
            // The wire moves, fastest just short of the snap.
            double speed = 0.004 + 0.012 * Math.min(1, (tension - BITE) / (SNAP - BITE));
            double before = drawn;
            drawn += speed;
            for (double f : flaws[die]) if (before < f && drawn >= f) tension += bench.jolt(); // it catches on a flaw
            moving++;
            double band = 0.04 * window;
            even += tension >= SWEET_LO - band && tension <= SWEET_HI + band ? 1
                    : Math.max(0, 1 - Math.min(Math.abs(tension - SWEET_LO), Math.abs(tension - SWEET_HI)) * 4);
        }
        if (tension >= SNAP) {
            snaps++;
            tension = 0;
            // Back to the last third; with a ratchet, back to the die's start.
            drawn = bench.ratchet() ? 0 : Math.floor(drawn * 3 / LENGTH) * LENGTH / 3;
            return;
        }
        if (drawn >= LENGTH) {
            die++;
            drawn = 0;
            tension = 0;
            hardness += 1;
        }
    }

    public boolean done() {
        return die >= dies || ticks >= MAX_TICKS;
    }

    public int die() {
        return die;
    }

    public double drawn() {
        return drawn;
    }

    public double tension() {
        return tension;
    }

    public double hardness() {
        return hardness;
    }

    public boolean annealing() {
        return annealing > 0;
    }

    public int snaps() {
        return snaps;
    }

    public int ticks() {
        return ticks;
    }

    /** How near the next flaw is on this die's run (1 right on it, 0 far), for the wire's darkening. */
    public double flawNear() {
        if (die >= dies) return 0;
        double best = 0;
        for (double f : flaws[die]) if (f > drawn) best = Math.max(best, 1 - Math.min(1, (f - drawn) / 0.08));
        return best;
    }

    /** The dies finished, counting the share of the one under way. */
    public double progress() {
        return Math.min(1, (die + Math.min(1, drawn / LENGTH)) / dies);
    }

    /** Quality, 0..1: the tension held even while the wire moved, less 12% a snap, scaled by how much was drawn. */
    public double score() {
        double steady = moving == 0 ? 0 : even / moving;
        return Math.max(0, Math.min(1, steady * progress() - 0.12 * snaps));
    }

    public StageReport report() {
        double steady = moving == 0 ? 0 : even / moving;
        return StageReport.of(score())
                .line("report.relicforge.wire.drawn", Math.min(die, dies) + "/" + dies, StageReport.tone(progress(), 0.99, 0.6))
                .line("report.relicforge.wire.even", StageReport.pct(steady), StageReport.tone(steady, 0.85, 0.6))
                .line("report.relicforge.wire.snaps", String.valueOf(snaps), snaps == 0 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
                .build();
    }

    public List<String> encode() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < log.length(); i += 500) out.add(log.substring(i, Math.min(log.length(), i + 500)));
        return out;
    }

    public static WireGame replay(long seed, int level, double window, List<String> lines) {
        return replay(seed, level, window, null, lines);
    }

    public static WireGame replay(long seed, int level, double window, Drawbench bench, List<String> lines) {
        WireGame g = new WireGame(seed, level, window, bench);
        for (String s : lines) {
            for (int i = 0; i < s.length() && !g.done(); i++) {
                char ch = s.charAt(i);
                if (ch >= 'a' && ch <= 'p') {
                    g.tick((ch - 'a') & 7, ((ch - 'a') & 8) != 0);
                    continue;
                }
                // A log from before the crank had a speed: held or not.
                int c = ch - '@';
                if (c < 0 || c > 3) return g;
                g.tick((c & 1) != 0, (c & 2) != 0);
            }
        }
        return g;
    }
}
