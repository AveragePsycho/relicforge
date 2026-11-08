package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework), reworked rf789 (Jams 2026-11-08: "a limited number of unconstrained hammer strikes to manipulate
 * the material to fill the intended shape, with the material starting too small on average"): the anvil for a cast work.
 *
 * <p>The piece lies flat on the anvil's face, seen from above, over the mold's outline chalked round it
 * ({@link Mold#profile}, drawn mirrored about the centre line). It's a grid of cells, each holding some thickness of metal.
 * The cast comes out of the mold small and thick, a lump inside the outline, so the smith has to spread it out to fill.
 * A blow can land anywhere: it thins the metal under the hammer's face and pushes what it took outward, past the edge of
 * the face, so a blow near an edge pushes the edge out. Holding the button lifts the hammer (a harder blow, a wider
 * face); held past the top it comes down heavy, which moves the most but cracks a piece that has cooled. Metal pushed
 * off the anvil's face is lost; metal pushed outside the outline is spill and counts against the form.
 *
 * <p>Form is how much of the outline the piece covers (a cell counts once it's at least {@link #COVER} thick), less the
 * spill outside it. The piece cools as the smith works (a cooler piece moves less), and striking it once it has gone black
 * cracks it. The swings per heat come from the anvil's level ({@link StationLevel#swings}). The client sends each blow; the
 * server replays them.
 *
 * <p>Expandable stations: the anvil as built ({@link Anvil}). A long piece wants a bed as long as itself; on a shorter one
 * its end hangs off and blows there move half. The horn gives a draw stroke (pushes the metal only lengthwise, to draw
 * the piece out), the hardy hole a cut (trims metal away for good, to clear spill; a cut struck too soft costs a second
 * swing), the hammer rack a light hammer (a small face) and then a sledge (a broad face, still broader with a striker
 * beside the smith), and the slack tub one dip that brings the heat back up but leaves the piece work-hardened.
 */
public final class ShapeGame {
    /** The piece's grid: {@link #GX} cells along (two to a mold column) by {@link #GY} across. */
    public static final int GX = Mold.COLUMNS * 2, GY = 20;
    /** How far across the grid reaches either side of the centre line, in the profile's widths. */
    public static final double HALF = 1.25;
    /** A cell this thick counts as covered. */
    public static final double COVER = 0.5;
    /** A piece below this heat moves little, and a heavy blow cracks it; below {@link #BLACK} any blow cracks it. */
    public static final double COOL = 0.35, BLACK = 0.12;
    /** How long the hammer takes to lift from rest to the top of the meter, in ticks. */
    public static final int LIFT = 22;
    /** The meter below which a blow is a tap, and above which (held past the top) it comes down heavy. */
    public static final double TAP_BELOW = 0.45, HEAVY_ABOVE = 1.0;
    /** How much of a cell's metal a full blow takes, the least a blow leaves, and the thickness flowing metal fills to. */
    public static final double TAKE = 0.8, KEEP = 0.55, FULL = 0.7;
    /** What each cell of spill outside the outline costs against the form, as a share of a cell filled inside it. */
    public static final double SPILL_COST = 0.6;

    /** How many rings past the hammer's face pushed metal flows before it piles up. */
    static final int REACH = 8;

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

    /**
     * One blow: the tick it fell on, where it landed ({@code x} along and {@code y} across the grid, in cells, anywhere on
     * the face), where the meter stood when it was let go, and its stroke and hammer.
     */
    public record Strike(int tick, double x, double y, double meter, Stroke stroke, Hammer hammer) {
        /** Kept to a hundredth of a cell and a thousandth of the meter, so a blow plays the same live and replayed. */
        public Strike {
            x = Math.round(Math.max(-2, Math.min(GX + 2, x)) * 100) / 100.0;
            y = Math.round(Math.max(-2, Math.min(GY + 2, y)) * 100) / 100.0;
            meter = Math.round(Math.max(0, Math.min(2, meter)) * 1000) / 1000.0;
            stroke = stroke == null ? Stroke.PLAIN : stroke;
            hammer = hammer == null ? Hammer.HAND : hammer;
        }

        public Strike(int tick, double x, double y, double meter) {
            this(tick, x, y, meter, Stroke.PLAIN, Hammer.HAND);
        }

        public String encode() {
            return tick + "," + Math.round(x * 100) + "," + Math.round(y * 100) + "," + Math.round(meter * 1000) + ","
                    + (stroke.ordinal() + 4 * hammer.ordinal());
        }

        public static Strike decode(String s) {
            try {
                String[] p = s.split(",");
                if (p.length < 5) return null;
                int mode = Integer.parseInt(p[4]);
                Stroke st = Stroke.values()[Math.max(0, Math.min(3, mode % 4))];
                Hammer h = Hammer.values()[Math.max(0, Math.min(2, mode / 4))];
                return new Strike(Integer.parseInt(p[0]), Integer.parseInt(p[1]) / 100.0, Integer.parseInt(p[2]) / 100.0,
                        Integer.parseInt(p[3]) / 1000.0, st, h);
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
    private final double[] profile;
    private final boolean[][] inside = new boolean[GX][GY];
    private final double[][] thick = new double[GX][GY];
    private final int area;
    private final double startForm;
    private final List<Blow> blows = new ArrayList<>();
    private int cracks, dipTick = -1, cuts;

    /**
     * @param integrity the pour's integrity: a poorer pour comes out smaller and lumpier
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
        this.profile = Mold.profile(kind);
        int a = 0;
        double cx = 0;
        for (int i = 0; i < GX; i++) {
            for (int j = 0; j < GY; j++) {
                inside[i][j] = Math.abs(across(j)) <= profile[i / 2];
                if (inside[i][j]) {
                    a++;
                    cx += i + 0.5;
                }
            }
        }
        area = Math.max(1, a);
        cx = a == 0 ? GX / 2.0 : cx / a;
        // The cast: the outline shrunk toward its middle (smaller the worse the pour, and lumpy), the metal piled thick.
        SeededRandom r = new SeededRandom(seed).fork("cast-lump");
        double q = Math.max(0, Math.min(1, integrity));
        double sx = 0.62 + 0.12 * q + 0.06 * (r.nextDouble() - 0.5), sy = 0.66 + 0.12 * q + 0.06 * (r.nextDouble() - 0.5);
        double amp = 0.06 + 0.16 * (1 - q);
        double p1 = r.nextDouble() * 6.28, p2 = r.nextDouble() * 6.28;
        // Enough metal to fill the outline, give or take: a poor pour runs a little short.
        double volume = area * (0.98 + 0.12 * r.nextDouble() - 0.08 * (1 - q));
        int start = 0;
        for (int i = 0; i < GX; i++) {
            double lump = 1 + amp * (Math.sin(i * 0.45 + p1) + 0.6 * Math.sin(i * 0.9 + p2));
            double xi = cx + (i + 0.5 - cx) / (sx * lump);
            int col = (int) Math.floor(xi / 2);
            if (xi < 0 || col >= Mold.COLUMNS) continue;
            for (int j = 0; j < GY; j++) {
                if (Math.abs(across(j)) / (sy * lump) <= profile[col]) {
                    thick[i][j] = 1;
                    start++;
                }
            }
        }
        if (start == 0) {
            // A shape too thin to shrink: a lump in the middle.
            int i0 = (int) cx;
            for (int i = Math.max(0, i0 - 3); i < Math.min(GX, i0 + 3); i++) for (int j = GY / 2 - 2; j < GY / 2 + 2; j++) {
                thick[i][j] = 1;
                start++;
            }
        }
        double each = volume / start;
        for (int i = 0; i < GX; i++) for (int j = 0; j < GY; j++) if (thick[i][j] > 0) thick[i][j] = each * (0.92 + 0.16 * r.nextDouble());
        startForm = form();
    }

    private ShapeGame(ShapeGame o) {
        kind = o.kind;
        window = o.window;
        swings = o.swings;
        heat0 = o.heat0;
        anvil = o.anvil;
        profile = o.profile;
        area = o.area;
        startForm = o.startForm;
        for (int i = 0; i < GX; i++) {
            System.arraycopy(o.inside[i], 0, inside[i], 0, GY);
            System.arraycopy(o.thick[i], 0, thick[i], 0, GY);
        }
        blows.addAll(o.blows);
        cracks = o.cracks;
        dipTick = o.dipTick;
        cuts = o.cuts;
    }

    /** A copy to try a blow on (the guide's ghost smith weighs its blows this way). */
    public ShapeGame copy() {
        return new ShapeGame(this);
    }

    /** Where row {@code j}'s middle lies across the piece, in the profile's widths (0 the centre line). */
    public static double across(int j) {
        return ((j + 0.5) / GY * 2 - 1) * HALF;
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

    /** The first grid cell along that hangs off a bed too short for the piece (blows from here on move half). */
    public int overhang() {
        int want = bedFor(kind), bed = Math.max(1, anvil.bed());
        if (bed >= want) return GX;
        return (int) Math.round(GX * bed / (double) want);
    }

    /** From white-hot to cold in two minutes, as a workpiece cools in the hand. */
    public static final int COOL_TICKS = 2400;

    /** What a release at {@code meter} makes. */
    public Blow blow(double meter) {
        if (meter < 0.12) return Blow.WHIFF;
        if (meter < TAP_BELOW) return Blow.TAP;
        if (meter <= HEAVY_ABOVE) return Blow.CLEAN;
        return Blow.HEAVY;
    }

    /** The radius of the hammer's face, in cells, for a hammer and how high it was lifted. */
    public double radius(Hammer h, double meter) {
        double base = switch (h) {
            case HAND -> 1.3;
            case LIGHT -> 0.85;
            case SLEDGE -> anvil.striker() ? 2.2 : 1.9;
        };
        return base + 0.55 * Math.min(1.2, meter);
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
        Blow b = blow(s.meter());
        double heat = heatAt(s.tick());
        if (heat < BLACK || b == Blow.HEAVY && heat < COOL) cracks++;
        double power = switch (b) {
            case WHIFF -> 0.1;
            case TAP -> 0.3 + 0.7 * s.meter();
            case CLEAN -> 0.6 + 0.6 * s.meter();
            case HEAVY -> 1.6;
        };
        if (hammer == Hammer.LIGHT) power *= 0.8;
        if (hammer == Hammer.SLEDGE) power *= 1.3;
        if (s.x() >= overhang()) power *= 0.5;
        if (dipTick >= 0 && s.tick() >= dipTick) power *= HARDENED;
        double h = Math.max(0.15, Math.min(1, (heat - BLACK) / 0.5));
        double rad = radius(hammer, s.meter());
        double pool = 0;
        int i0 = (int) Math.floor(s.x() - rad - 1), i1 = (int) Math.ceil(s.x() + rad + 1);
        int j0 = (int) Math.floor(s.y() - rad - 1), j1 = (int) Math.ceil(s.y() + rad + 1);
        for (int i = Math.max(0, i0); i < Math.min(GX, i1); i++) {
            for (int j = Math.max(0, j0); j < Math.min(GY, j1); j++) {
                double dx = i + 0.5 - s.x(), dy = j + 0.5 - s.y(), d = Math.hypot(dx, dy);
                if (d > rad || thick[i][j] <= KEEP) continue;
                double fall = 1 - 0.5 * d / rad;
                double take = Math.min(thick[i][j] - KEEP, thick[i][j] * TAKE * power * h * fall);
                if (take <= 0) continue;
                thick[i][j] -= take;
                if (stroke == Stroke.CUT) continue; // cut away on the hardy: gone
                pool += take;
            }
        }
        if (stroke != Stroke.CUT) flow(s.x(), s.y(), rad, stroke == Stroke.DRAW, pool);
        if (stroke == Stroke.CUT) cuts++;
        blows.add(b);
        // A cut struck too soft costs a second swing.
        if (stroke == Stroke.CUT && b != Blow.CLEAN && !done()) blows.add(Blow.WHIFF);
        return b;
    }

    /**
     * The metal pushed out from under the hammer flows outward from where it fell, ring by ring: each ring tops up its thin
     * cells to flush before the rest goes on, so it fills the hollows nearest the blow first and then pushes the edge out
     * there. A draw over the horn flows only lengthwise. Past the anvil's face it's lost; what's left after {@link #REACH}
     * rings piles up on the last.
     */
    private void flow(double x, double y, double rad, boolean draw, double pool) {
        int r0 = (int) Math.floor(rad), r1 = r0 + REACH;
        int i0 = (int) Math.floor(x - r1 - 1), i1 = (int) Math.ceil(x + r1 + 1);
        int j0 = (int) Math.floor(y - r1 - 1), j1 = (int) Math.ceil(y + r1 + 1);
        for (int ring = r0; ring <= r1 && pool > 1e-6; ring++) {
            double room = 0;
            List<int[]> cells = new ArrayList<>();
            for (int i = i0; i <= i1; i++) {
                for (int j = j0; j <= j1; j++) {
                    double dx = i + 0.5 - x, dy = j + 0.5 - y;
                    double d = draw ? Math.abs(dx) : Math.hypot(dx, dy);
                    if (draw && Math.abs(dy) > rad) continue;
                    if (d < ring || d >= ring + 1 || d < rad) continue;
                    boolean on = i >= 0 && j >= 0 && i < GX && j < GY;
                    double rm = on ? Math.max(0, FULL - thick[i][j]) : FULL;
                    if (rm <= 0 && ring < r1) continue;
                    cells.add(new int[] {i, j});
                    room += ring < r1 ? rm : 1;
                }
            }
            if (room <= 0) continue;
            double share = Math.min(1, pool / room), used = 0;
            for (int[] c : cells) {
                boolean on = c[0] >= 0 && c[1] >= 0 && c[0] < GX && c[1] < GY;
                double rm = ring < r1 ? (on ? Math.max(0, FULL - thick[c[0]][c[1]]) : FULL) : 1;
                double put = ring < r1 ? rm * share : pool / room;
                if (on) thick[c[0]][c[1]] += put; // off the face, it's lost
                used += put;
            }
            pool -= used;
        }
    }

    public boolean done() {
        return blows.size() >= swings;
    }

    public int swingsLeft() {
        return Math.max(0, swings - blows.size());
    }

    /** The share of the outline the piece covers, 0..1. */
    public double fill() {
        int n = 0;
        for (int i = 0; i < GX; i++) for (int j = 0; j < GY; j++) if (inside[i][j] && thick[i][j] >= COVER) n++;
        return n / (double) area;
    }

    /** The piece spread outside the outline, as a share of the outline's area. */
    public double spill() {
        int n = 0;
        for (int i = 0; i < GX; i++) for (int j = 0; j < GY; j++) if (!inside[i][j] && thick[i][j] >= COVER) n++;
        return n / (double) area;
    }

    /** How far the piece stands from the outline: 1 less its form, before clamping. */
    public double error() {
        return 1 - (fill() - SPILL_COST * spill());
    }

    /** Form, 0..1: how much of the outline the piece fills, less the spill outside it. */
    public double form() {
        return Math.max(0, Math.min(1, fill() - SPILL_COST * spill()));
    }

    public double startForm() {
        return startForm;
    }

    public int cracks() {
        return cracks;
    }

    public List<Blow> blows() {
        return List.copyOf(blows);
    }

    /** The metal's thickness in cell ({@code i, j}): 1 is a cell filled flush, 0 bare anvil. */
    public double thickness(int i, int j) {
        return thick[i][j];
    }

    /** Whether cell ({@code i, j}) lies inside the outline. */
    public boolean inside(int i, int j) {
        return inside[i][j];
    }

    public StageReport report() {
        double f = form();
        return StageReport.of(f)
                .line("report.relicforge.shape.from", StageReport.pct(startForm), StageReport.Tone.PLAIN)
                .line("report.relicforge.shape.fill", StageReport.pct(fill()), StageReport.tone(fill(), 0.9, 0.7))
                .line("report.relicforge.shape.spill", StageReport.pct(spill()), spill() <= 0.05 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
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
