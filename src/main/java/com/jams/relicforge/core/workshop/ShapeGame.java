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
 *
 * <p>Expandable stations: the anvil as built ({@link Anvil}). A long piece (a greatsword, a polearm) wants a bed as long
 * as itself; on a shorter one its end hangs off and blows there move half. The horn gives a draw stroke (smooths into
 * the neighbours, and a light draw keeps a run going), the hardy hole a cut (trims metal away and lifts the ceiling a
 * run can add; a cut that isn't clean costs a swing), the hammer rack a light hammer and then a sledge (double, but its
 * band shrinks without a striker), and the slack tub one dip that brings the heat back up but leaves the piece
 * work-hardened.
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

    /** The stroke a blow is: plain, a draw over the horn, a cut on the hardy, or the slack tub's dip (no blow at all). */
    public enum Stroke { PLAIN, DRAW, CUT, DIP }

    /** The hammer in hand: the smith's own, the rack's light hammer, or its sledge. */
    public enum Hammer { HAND, LIGHT, SLEDGE }

    /**
     * Expandable stations: the anvil as built. {@code bed} is its bed's length (1 to 3), {@code hammers} how many the rack
     * holds (1 light, 2 light and sledge), {@code striker} whether a second smith strikes beside this one.
     */
    public record Anvil(int bed, boolean horn, boolean hardy, int hammers, boolean slack, boolean striker) {
        /** An anvil with nothing to say: no bed to hang off, no parts (old works, practice). */
        public static final Anvil BARE = new Anvil(3, false, false, 0, false, false);

        /** The rig note a striker beside the anvil leaves. */
        public static final String STRIKER = "striker";

        public static Anvil of(Rig rig) {
            if (rig == null || rig.station().isEmpty()) return new Anvil(3, false, false, 0, false, rig != null && rig.has(STRIKER));
            return new Anvil(rig.size(), rig.has("horn"), rig.has("hardy"), rig.count("hammer_rack"), rig.has("slack_tub"), rig.has(STRIKER));
        }

        public boolean has(Hammer h) {
            return h == Hammer.HAND || h == Hammer.LIGHT && hammers >= 1 || h == Hammer.SLEDGE && hammers >= 2;
        }

        public boolean has(Stroke s) {
            return s == Stroke.PLAIN || s == Stroke.DRAW && horn || s == Stroke.CUT && hardy || s == Stroke.DIP && slack;
        }
    }

    /** How long a bed a piece of {@code kind} wants: 3 for the long weapons, 2 for blades, bows and chestplates, else 1. */
    public static int bedFor(ArtifactKind kind) {
        if (kind == null) return 1;
        return switch (kind) {
            case GREATSWORD, POLEARM, SPEAR, SCYTHE, STAFF -> 3;
            case BLADE, KATANA, RAPIER, BATTLEAXE, BOW, CHESTPLATE -> 2;
            default -> 1;
        };
    }

    /** What the slack tub's dip brings back, and how much less every later blow moves (the piece work-hardens). */
    public static final double DIP_HEAT = 0.25, HARDENED = 0.85;

    /** One blow: the tick it fell on, the column struck, where the meter stood when it was let go, and its stroke and hammer. */
    public record Strike(int tick, int column, double meter, Stroke stroke, Hammer hammer) {
        /** The meter is kept to a thousandth, as it travels, so a blow plays the same live and replayed. */
        public Strike {
            meter = Math.round(Math.max(0, Math.min(2, meter)) * 1000) / 1000.0;
            stroke = stroke == null ? Stroke.PLAIN : stroke;
            hammer = hammer == null ? Hammer.HAND : hammer;
        }

        public Strike(int tick, int column, double meter) {
            this(tick, column, meter, Stroke.PLAIN, Hammer.HAND);
        }

        public String encode() {
            String base = tick + "," + column + "," + Math.round(meter * 1000);
            int mode = stroke.ordinal() + 4 * hammer.ordinal();
            return mode == 0 ? base : base + "," + mode;
        }

        public static Strike decode(String s) {
            try {
                String[] p = s.split(",");
                int mode = p.length > 3 ? Integer.parseInt(p[3]) : 0;
                Stroke st = Stroke.values()[Math.max(0, Math.min(3, mode % 4))];
                Hammer h = Hammer.values()[Math.max(0, Math.min(2, mode / 4))];
                return new Strike(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]) / 1000.0, st, h);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    public final ArtifactKind kind;
    public final double window;
    public final int swings;
    public final double heat0;
    public final Anvil anvil;
    private final double[] target, widths;
    private final double startError;
    private final List<Blow> blows = new ArrayList<>();
    private int cracks, streak, longest, dipTick = -1, cuts;

    /**
     * @param integrity the pour's integrity: a poorer pour comes out lumpier
     * @param heat0     the work's heat when it reached the anvil
     */
    public ShapeGame(ArtifactKind kind, long seed, double integrity, int swings, double window, double heat0) {
        this(kind, seed, integrity, swings, window, heat0, Anvil.BARE);
    }

    public ShapeGame(ArtifactKind kind, long seed, double integrity, int swings, double window, double heat0, Anvil anvil) {
        this.kind = kind;
        this.anvil = anvil == null ? Anvil.BARE : anvil;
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
        double h = heat0 - Math.max(0, tick) / (double) COOL_TICKS;
        if (dipTick >= 0 && tick >= dipTick) h += DIP_HEAT;
        return Math.max(0, Math.min(1, h));
    }

    /** Whether the slack tub's dip has been taken. */
    public boolean dipped() {
        return dipTick >= 0;
    }

    /** The first column of the piece that hangs off a bed too short for it (columns from here on move half). */
    public int overhang() {
        int want = bedFor(kind), bed = Math.max(1, anvil.bed());
        if (bed >= want) return Mold.COLUMNS;
        return (int) Math.round(Mold.COLUMNS * bed / (double) want);
    }

    /** From white-hot to cold in two minutes, as a workpiece cools in the hand. */
    public static final int COOL_TICKS = 2400;

    /** The top of the gold band: wider at a better anvil. */
    public double goldTop() {
        return goldTop(Hammer.HAND);
    }

    /** The top of the gold band for a hammer: the light one's is half again as wide, the sledge's narrower without a striker. */
    public double goldTop(Hammer h) {
        double band = 0.14 * window;
        if (h == Hammer.LIGHT) band *= 1.5;
        if (h == Hammer.SLEDGE && !anvil.striker()) band *= 0.6;
        return Math.min(0.97, GOLD + band);
    }

    /** What a release at {@code meter} makes. */
    public Blow blow(double meter) {
        return blow(meter, Hammer.HAND);
    }

    public Blow blow(double meter, Hammer h) {
        if (meter < 0.25) return Blow.WHIFF;
        if (meter < GOLD) return Blow.TAP;
        if (meter <= goldTop(h)) return Blow.CLEAN;
        return Blow.HEAVY;
    }

    /** One blow. Ignored once the swings are spent. */
    public Blow strike(Strike s) {
        if (done() || s == null) return null;
        Stroke stroke = anvil.has(s.stroke()) ? s.stroke() : Stroke.PLAIN;
        Hammer hammer = anvil.has(s.hammer()) ? s.hammer() : Hammer.HAND;
        if (stroke == Stroke.DIP) {
            // The slack tub: once, and it isn't a blow.
            if (dipTick < 0) dipTick = s.tick();
            return null;
        }
        int c = Math.max(0, Math.min(Mold.COLUMNS - 1, s.column()));
        Blow b = blow(s.meter(), hammer);
        double heat = heatAt(s.tick());
        if (heat < BLACK || b == Blow.HEAVY && heat < COOL) cracks++;
        double power = switch (b) {
            case WHIFF -> 0.1;
            case TAP -> TAP;
            case CLEAN -> CLEAN;
            case HEAVY -> HEAVY;
        };
        if (hammer == Hammer.LIGHT) power *= 0.6;
        if (hammer == Hammer.SLEDGE) power *= 1.8;
        if (c >= overhang()) power *= 0.5;
        if (dipTick >= 0 && s.tick() >= dipTick) power *= HARDENED;
        double h = Math.max(0.15, Math.min(1, (heat - BLACK) / 0.5));
        double amount = Math.min(widths[c] - 0.02, MOVE * power * h);
        switch (stroke) {
            case DRAW -> {
                // Over the horn: less taken, all of it worked into the neighbours.
                amount *= 0.8;
                widths[c] -= amount;
                push(c - 1, amount * 0.45);
                push(c + 1, amount * 0.45);
            }
            case CUT -> {
                // On the hardy: the metal is cut away, not pushed anywhere.
                amount = Math.min(widths[c] - 0.02, amount * 1.2);
                widths[c] -= amount;
                cuts++;
            }
            default -> {
                widths[c] -= amount;
                push(c - 1, amount * 0.3);
                push(c + 1, amount * 0.3);
                push(c - 2, amount * 0.2);
                push(c + 2, amount * 0.2);
            }
        }
        blows.add(b);
        // A cut that isn't clean costs a second swing.
        if (stroke == Stroke.CUT && b != Blow.CLEAN && !done()) blows.add(Blow.WHIFF);
        if (b == Blow.CLEAN) longest = Math.max(longest, ++streak);
        else if (!(stroke == Stroke.DRAW && b == Blow.TAP)) streak = 0;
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
        double ceiling = anvil.hardy() ? 0.08 : 0.05;
        return Math.max(0, Math.min(1, base + Math.min(ceiling, 0.01 * longest)));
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
        return replay(kind, seed, integrity, swings, window, heat0, Anvil.BARE, blows);
    }

    public static ShapeGame replay(ArtifactKind kind, long seed, double integrity, int swings, double window, double heat0, Anvil anvil,
                                   List<String> blows) {
        ShapeGame g = new ShapeGame(kind, seed, integrity, swings, window, heat0, anvil);
        int last = -LIFT;
        for (String s : blows) {
            Strike st = Strike.decode(s);
            if (st == null) continue;
            if (st.stroke() == Stroke.DIP) {
                g.strike(st);
                continue;
            }
            // Blows come in order, and a hammer can't fall faster than it lifts halfway.
            if (st.tick() < last + LIFT / 3) continue;
            last = st.tick();
            g.strike(st);
        }
        return g;
    }

    public int cuts() {
        return cuts;
    }
}
