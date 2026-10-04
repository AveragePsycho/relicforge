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
 */
public final class ResonanceGame {
    public static final int DURATION = 400;
    static final double DRIFT = 0.35;
    static final double STRAIN = 0.0025;

    public final List<String> elements;
    public final double tolerance;
    private final double[] angle, drift;
    private final int[][] score;
    private int tick;
    private double strain;
    private boolean sealed, collapsed;

    public ResonanceGame(List<String> elements, SynergyTable synergies, double window, long seed) {
        this.elements = List.copyOf(elements);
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

    public int rings() {
        return angle.length;
    }

    public double angle(int ring) {
        return angle[ring];
    }

    public void turn(int ring, double degrees) {
        if (done() || ring < 0 || ring >= angle.length) return;
        angle[ring] = wrap(angle[ring] + degrees);
    }

    public void tick() {
        if (done()) return;
        for (int i = 0; i < angle.length; i++) {
            double d = drift[i];
            if (d != 0 && heldBySynergy(i)) d *= 0.5;
            angle[i] = wrap(angle[i] + d);
        }
        double pressure = 0;
        for (int i = 0; i < angle.length; i++)
            for (int j = i + 1; j < angle.length; j++)
                pressure += Math.max(0, -score[i][j]);
        strain += STRAIN * pressure * (1 - meanAlignment());
        if (strain >= 1) collapsed = true;
        tick++;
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
        return Math.min(1, meanAlignment() + 0.05 * synergies());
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
