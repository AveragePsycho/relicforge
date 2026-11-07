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
 */
public final class WireGame {
    public static final int MAX_TICKS = 900, ANNEAL_TICKS = 20;
    public static final double BITE = 0.35, SWEET_LO = 0.55, SWEET_HI = 0.85, SNAP = 1.0, LENGTH = 1.0;

    public final int level, dies;
    public final double window;
    private final double[][] flaws;
    private int die, ticks, snaps, annealing, moving;
    private double drawn, tension, hardness, even;
    private final StringBuilder log = new StringBuilder();

    /** The dies a plate has at a bench of this level: three, a fourth from level 2, a fifth from level 4. */
    public static int dies(int level) {
        return 3 + (level >= 2 ? 1 : 0) + (level >= 4 ? 1 : 0);
    }

    public WireGame(long seed, int level, double window) {
        this.level = Math.max(1, level);
        this.window = Math.max(0.5, window);
        this.dies = dies(this.level);
        SeededRandom r = new SeededRandom(seed).fork("wire");
        flaws = new double[dies][];
        for (int d = 0; d < dies; d++) {
            int n = 1 + (r.chance(0.5) ? 1 : 0);
            flaws[d] = new double[n];
            for (int k = 0; k < n; k++) flaws[d][k] = 0.2 + 0.65 * r.nextDouble();
        }
    }

    public void tick(boolean pull, boolean anneal) {
        if (done()) return;
        ticks++;
        log.append((char) ('@' + (pull ? 1 : 0) + (anneal ? 2 : 0)));
        if (annealing > 0) {
            annealing--;
            tension *= 0.8;
            if (annealing == 0) hardness = 0;
            return;
        }
        if (anneal && level >= 3 && hardness > 0) {
            annealing = ANNEAL_TICKS;
            return;
        }
        double climb = 0.03 * (1 + 0.45 * hardness) / Math.sqrt(window);
        if (pull) tension += climb;
        else tension = Math.max(0, tension - 0.06);
        if (tension >= BITE) {
            // The wire moves, fastest just short of the snap.
            double speed = 0.004 + 0.012 * Math.min(1, (tension - BITE) / (SNAP - BITE));
            double before = drawn;
            drawn += speed;
            for (double f : flaws[die]) if (before < f && drawn >= f) tension += 0.22; // it catches on a flaw
            moving++;
            double band = 0.04 * window;
            even += tension >= SWEET_LO - band && tension <= SWEET_HI + band ? 1
                    : Math.max(0, 1 - Math.min(Math.abs(tension - SWEET_LO), Math.abs(tension - SWEET_HI)) * 4);
        }
        if (tension >= SNAP) {
            snaps++;
            tension = 0;
            drawn = Math.floor(drawn * 3 / LENGTH) * LENGTH / 3; // back to the last third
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
        WireGame g = new WireGame(seed, level, window);
        for (String s : lines) {
            for (int i = 0; i < s.length() && !g.done(); i++) {
                int c = s.charAt(i) - '@';
                if (c < 0 || c > 3) return g;
                g.tick((c & 1) != 0, (c & 2) != 0);
            }
        }
        return g;
    }
}
