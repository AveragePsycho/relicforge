package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework): the anvil for a cast work. The rough cast lies over the mold's ghost outline
 * ({@link Mold#profile}): lumpy where the pour was poor, with bulges outside the outline and hollows inside it. Each
 * swing is two choices:
 *
 * <ol>
 *   <li><b>Where</b> (judgement): the column struck. A blow thins the metal under it and pushes it into its neighbours,
 *       so a bulge struck spreads into the hollow beside it, and the wrong side makes things worse.</li>
 *   <li><b>How hard</b> (rhythm): the hammer is lifted while the button is held and falls when it's let go. Let go on the
 *       gold band and it's a clean blow; early is a tap; late is a heavy blow that moves twice as much and cracks a
 *       piece that has cooled.</li>
 * </ol>
 *
 * The piece cools as the smith works (a cooler piece moves less), and striking it once it has gone black cracks it.
 * Form is how close the piece comes to the outline, lifted a little by a run of clean blows. The swings per heat come
 * from the anvil's level ({@link StationLevel#swings}). The client sends each blow; the server replays them.
 */
public final class ShapeGame {
    /** Gold band: a release from here to {@link #goldTop} is clean. */
    public static final double GOLD = 0.72;
    /** A piece below this heat moves little, and a heavy blow cracks it; below {@link #BLACK} any blow cracks it. */
    public static final double COOL = 0.35, BLACK = 0.12;
    /** How long the hammer takes to lift from rest to the top of the meter, in ticks. */
    public static final int LIFT = 22;
    static final double MOVE = 0.07, ERR_SCALE = 0.11;
    static final double TAP = 0.35, CLEAN = 1.0, HEAVY = 1.7;

    public enum Blow { WHIFF, TAP, CLEAN, HEAVY }

    /** One blow: the tick it fell on, the column struck and where the meter stood when it was let go. */
    public record Strike(int tick, int column, double meter) {
        /** The meter is kept to a thousandth, as it travels, so a blow plays the same live and replayed. */
        public Strike {
            meter = Math.round(Math.max(0, Math.min(2, meter)) * 1000) / 1000.0;
        }

        public String encode() {
            return tick + "," + column + "," + Math.round(meter * 1000);
        }

        public static Strike decode(String s) {
            try {
                String[] p = s.split(",");
                return new Strike(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]) / 1000.0);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    public final ArtifactKind kind;
    public final double window;
    public final int swings;
    public final double heat0;
    private final double[] target, widths;
    private final double startError;
    private final List<Blow> blows = new ArrayList<>();
    private int cracks, streak, longest;

    /**
     * @param integrity the pour's integrity: a poorer pour comes out lumpier
     * @param heat0     the work's heat when it reached the anvil
     */
    public ShapeGame(ArtifactKind kind, long seed, double integrity, int swings, double window, double heat0) {
        this.kind = kind;
        this.window = Math.max(0.5, window);
        this.swings = Math.max(1, swings);
        this.heat0 = heat0;
        this.target = Mold.profile(kind);
        this.widths = target.clone();
        // The cast's lumps: a few broad bumps and dips, larger the worse the pour.
        SeededRandom r = new SeededRandom(seed).fork("cast-lumps");
        double amp = 0.08 + 0.22 * (1 - Math.max(0, Math.min(1, integrity)));
        int bumps = 3 + r.nextInt(3);
        for (int b = 0; b < bumps; b++) {
            double centre = r.nextDouble() * (Mold.COLUMNS - 1), spread = 1.2 + r.nextDouble() * 2.2;
            double size = amp * (0.6 + 0.8 * r.nextDouble()) * (b % 2 == 0 ? 1 : -1);
            for (int i = 0; i < Mold.COLUMNS; i++) {
                double d = (i - centre) / spread;
                widths[i] += size * Math.exp(-d * d);
            }
        }
        for (int i = 0; i < Mold.COLUMNS; i++) widths[i] = clampWidth(widths[i]);
        startError = error();
    }

    /** The heat of the piece {@code tick} ticks into the game (it cools as it would in the hand). */
    public double heatAt(int tick) {
        return Math.max(0, heat0 - Math.max(0, tick) / (double) com.jams.relicforge.core.workshop.ShapeGame.COOL_TICKS);
    }

    /** From white-hot to cold in two minutes, as a workpiece cools in the hand. */
    public static final int COOL_TICKS = 2400;

    /** The top of the gold band: wider at a better anvil. */
    public double goldTop() {
        return Math.min(0.97, GOLD + 0.14 * window);
    }

    /** What a release at {@code meter} makes. */
    public Blow blow(double meter) {
        if (meter < 0.25) return Blow.WHIFF;
        if (meter < GOLD) return Blow.TAP;
        if (meter <= goldTop()) return Blow.CLEAN;
        return Blow.HEAVY;
    }

    /** One blow. Ignored once the swings are spent. */
    public Blow strike(Strike s) {
        if (done() || s == null) return null;
        int c = Math.max(0, Math.min(Mold.COLUMNS - 1, s.column()));
        Blow b = blow(s.meter());
        double heat = heatAt(s.tick());
        if (heat < BLACK || b == Blow.HEAVY && heat < COOL) cracks++;
        double power = switch (b) {
            case WHIFF -> 0.1;
            case TAP -> TAP;
            case CLEAN -> CLEAN;
            case HEAVY -> HEAVY;
        };
        double h = Math.max(0.15, Math.min(1, (heat - BLACK) / 0.5));
        double amount = Math.min(widths[c] - 0.02, MOVE * power * h);
        widths[c] -= amount;
        push(c - 1, amount * 0.3);
        push(c + 1, amount * 0.3);
        push(c - 2, amount * 0.2);
        push(c + 2, amount * 0.2);
        blows.add(b);
        if (b == Blow.CLEAN) longest = Math.max(longest, ++streak);
        else streak = 0;
        return b;
    }

    private void push(int c, double amount) {
        if (c < 0 || c >= Mold.COLUMNS) return; // pushed off the end: drawn out and lost
        widths[c] = clampWidth(widths[c] + amount);
    }

    private static double clampWidth(double w) {
        return Math.max(0.02, Math.min(1.2, w));
    }

    public boolean done() {
        return blows.size() >= swings;
    }

    public int swingsLeft() {
        return Math.max(0, swings - blows.size());
    }

    /** How far the piece stands from the outline: the mean gap over its columns. */
    public double error() {
        double sum = 0;
        for (int i = 0; i < Mold.COLUMNS; i++) sum += Math.abs(widths[i] - target[i]);
        return sum / Mold.COLUMNS;
    }

    /** Form, 0..1: how close the piece is to the outline, lifted by up to 5% for a run of clean blows. */
    public double form() {
        double base = Math.max(0, 1 - error() / ERR_SCALE);
        return Math.max(0, Math.min(1, base + Math.min(0.05, 0.01 * longest)));
    }

    public double startForm() {
        return Math.max(0, 1 - startError / ERR_SCALE);
    }

    public int cracks() {
        return cracks;
    }

    public int longestStreak() {
        return longest;
    }

    public List<Blow> blows() {
        return List.copyOf(blows);
    }

    public double width(int column) {
        return widths[column];
    }

    public double target(int column) {
        return target[column];
    }

    public StageReport report() {
        double f = form();
        return StageReport.of(f)
                .line("report.relicforge.shape.from", StageReport.pct(startForm()), StageReport.Tone.PLAIN)
                .line("report.relicforge.shape.form", StageReport.pct(f), StageReport.tone(f, 0.82, 0.64))
                .line("report.relicforge.shape.streak", longest, longest >= 4 ? StageReport.Tone.GOOD : StageReport.Tone.FAIR)
                .line("report.relicforge.shape.cracks", cracks, cracks == 0 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
                .build();
    }

    /** Replays a run of blows, as the server does. */
    public static ShapeGame replay(ArtifactKind kind, long seed, double integrity, int swings, double window, double heat0, List<String> blows) {
        ShapeGame g = new ShapeGame(kind, seed, integrity, swings, window, heat0);
        int last = -LIFT;
        for (String s : blows) {
            Strike st = Strike.decode(s);
            // Blows come in order, and a hammer can't fall faster than it lifts halfway.
            if (st == null || st.tick() < last + LIFT / 3) continue;
            last = st.tick();
            g.strike(st);
        }
        return g;
    }
}
