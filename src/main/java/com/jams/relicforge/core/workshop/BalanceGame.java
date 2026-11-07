package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.List;

/**
 * rf750 step 2 (forging rework): the Balance Beam (Jams, Q6 A). A hammer or mace head hangs from a pivot and tips to
 * its heavy side. File metal off the heavy side (the longer the file is held, the more comes off) or tap a lead wedge
 * into the light side, until it hangs level; every cut stays, so overdoing it tips it back. Then the dress: the file
 * sweeps once along the head's outline, and the smith bears down where the casting flash stands proud and lifts off
 * over clean metal (bearing down there thins it).
 *
 * The client sends its actions ("F,tick,side,held" files, "L,tick,side" wedges, "D,..." the dress's press per tick)
 * and the server replays them.
 *
 * <p>Expandable stations: the beam as built ({@link Beam}). A longer beam (more spans) reads finer, the head's tip
 * showing smaller imbalances, but asks it to hang truer. Each counterweight (a heavy weighted pressure plate) is one
 * coarse step to hang on a side ("C,tick,side"), three wedges' worth and no wedge's cost. A lantern lights the dress.
 */
public final class BalanceGame {
    public static final int CELLS = 60, DRESS_TICKS = 120, MAX_FILE = 40, MAX_WEDGES = 6;
    public static final double FILE_RATE = 0.012, WEDGE = 0.1, COUNTERWEIGHT = 0.3;

    /** Expandable stations: the beam as built. {@code span} counts the beam and its spans. */
    public record Beam(int span, int weights, boolean lantern) {
        public static final Beam BARE = new Beam(3, 0, false);

        public static Beam of(Rig rig) {
            if (rig == null || rig.station().isEmpty()) return BARE;
            return new Beam(rig.size(), rig.count("counterweight"), rig.has("lantern"));
        }

        /** How much the head's tip shows of an imbalance: more along a longer beam. */
        public double gain() {
            return Math.max(1, span / 3.0);
        }

        /** How truly the head must hang: the same up to three spans, tighter past it. */
        public double tolerance() {
            return Math.sqrt(3.0 / Math.max(3, span));
        }
    }

    public final double window;
    public final Beam beam;
    private int weightsHung;
    /** Right heavy when positive. */
    private double imbalance;
    private final double start;
    private double removed;
    private int wedges;
    private final boolean[] flash = new boolean[CELLS];
    private int flashCells, cleared, thinned;
    private boolean dressed;

    public BalanceGame(long seed, double window) {
        this(seed, window, Beam.BARE);
    }

    public BalanceGame(long seed, double window, Beam beam) {
        this.beam = beam == null ? Beam.BARE : beam;
        this.window = Math.max(0.5, window);
        SeededRandom r = new SeededRandom(seed).fork("balance");
        start = (0.3 + 0.5 * r.nextDouble()) * (r.chance(0.5) ? 1 : -1);
        imbalance = start;
        int bumps = 4 + r.nextInt(3);
        for (int b = 0; b < bumps; b++) {
            int c = r.nextInt(CELLS), w = 2 + r.nextInt(4);
            for (int i = c; i < Math.min(CELLS, c + w); i++) flash[i] = true;
        }
        for (boolean f : flash) if (f) flashCells++;
    }

    /** Files {@code held} ticks' worth off a side (+1 right, -1 left). */
    public void file(int side, int held) {
        if (dressed) return;
        double amt = FILE_RATE * Math.max(0, Math.min(MAX_FILE, held));
        imbalance -= Math.signum(side) * amt;
        removed += amt;
    }

    /** Taps a lead wedge into a side (+1 right, -1 left). */
    public void wedge(int side) {
        if (dressed || wedges >= MAX_WEDGES) return;
        wedges++;
        imbalance += Math.signum(side) * WEDGE;
    }

    /** Hangs a counterweight on a side (+1 right, -1 left), while the beam has one left. */
    public void counterweight(int side) {
        if (dressed || weightsHung >= beam.weights()) return;
        weightsHung++;
        imbalance += Math.signum(side) * COUNTERWEIGHT;
    }

    public int weightsLeft() {
        return beam.weights() - weightsHung;
    }

    /** The dress: per tick of the sweep, whether the file bore down. */
    public void dress(String presses) {
        if (dressed) return;
        dressed = true;
        boolean[] pressed = new boolean[CELLS];
        for (int k = 0; k < Math.min(DRESS_TICKS, presses.length()); k++) if (presses.charAt(k) == '1') pressed[k * CELLS / DRESS_TICKS] = true;
        for (int c = 0; c < CELLS; c++) {
            if (!pressed[c]) continue;
            if (flash[c]) {
                flash[c] = false;
                cleared++;
            } else {
                thinned++;
            }
        }
    }

    public double imbalance() {
        return imbalance;
    }

    public boolean flash(int cell) {
        return flash[cell];
    }

    public boolean dressed() {
        return dressed;
    }

    public int wedges() {
        return wedges;
    }

    /** How level it hangs, 0..1, less metal cut past what was needed and every wedge. */
    public double balance() {
        double level = Math.max(0, 1 - Math.abs(imbalance) / (0.25 * window * beam.tolerance()));
        double over = Math.max(0, removed - Math.abs(start));
        return Math.max(0, level - 0.5 * over - 0.03 * wedges);
    }

    public double dress() {
        double clean = CELLS - (flashCells);
        double d = flashCells == 0 ? 1 : cleared / (double) flashCells;
        return Math.max(0, d - 0.5 * (clean <= 0 ? 0 : thinned / clean));
    }

    public double score() {
        return Math.max(0, Math.min(1, 0.6 * balance() + 0.4 * dress()));
    }

    public StageReport report() {
        double s = score();
        return StageReport.of(s)
                .line("report.relicforge.balance.level", StageReport.pct(balance()), StageReport.tone(balance(), 0.85, 0.6))
                .line("report.relicforge.balance.dress", StageReport.pct(dress()), StageReport.tone(dress(), 0.85, 0.6))
                .line("report.relicforge.balance.wedges", wedges, wedges == 0 ? StageReport.Tone.GOOD : StageReport.Tone.FAIR)
                .build();
    }

    public static BalanceGame replay(long seed, double window, List<String> lines) {
        return replay(seed, window, Beam.BARE, lines);
    }

    public static BalanceGame replay(long seed, double window, Beam beam, List<String> lines) {
        BalanceGame g = new BalanceGame(seed, window, beam);
        for (String line : lines) {
            for (String e : line.split(";")) {
                if (e.isEmpty()) continue;
                try {
                    String[] p = e.split(",");
                    switch (p[0]) {
                        case "F" -> g.file(Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                        case "L" -> g.wedge(Integer.parseInt(p[2]));
                        case "C" -> g.counterweight(Integer.parseInt(p[2]));
                        case "D" -> g.dress(p.length > 1 ? p[1] : "");
                        default -> {
                        }
                    }
                } catch (RuntimeException ex) {
                    return g;
                }
            }
        }
        return g;
    }
}
