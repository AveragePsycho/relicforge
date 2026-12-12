package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.assembly.Gesture;
import com.jams.relicforge.core.assembly.SeatGame;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Px;

import java.util.List;

/**
 * Assemblies step 3: the Assembly Bench's screen, full screen, drawn here so the game and the offline previews match.
 * The piece stands in its vise in the middle (the screen draws it, the real held model, so the bench is an exact
 * mirror of the hand); its slots are cards round it with leader lines to where each part sits on the piece. Down the
 * left, the forging record and the parts that fit the chosen slot (from the pack and the room's Parts Racks); down the
 * right, the piece's numbers with a ghost for the part under the cursor, and the strain dial when the bench has a
 * gauge. The last seat reads on a meter at the bottom; while a part is being seated its gesture's gauge rings it.
 */
public final class AssemblyView {
    /** The bottom strip of key hints. */
    public static final int HINT = 14;
    /** Where the stage starts under the title plate. */
    public static final int TOP = 36;

    /** A slot card: its lang key, what's in it (a name, or null), its seat ("snug"...), and how it's shown. */
    public record Slot(String label, Object filled, String seat, int depth, boolean selected, boolean hover, boolean locked) {}

    /** A part that fits the chosen slot: its name, a second line (its material, or null), and how it's shown. */
    public record Cand(Object name, Object sub, boolean fits, boolean hover) {}

    /** A stat bar: now, with the part under the cursor (NaN for none), and the bar's full length. */
    public record Bar(String key, double now, double ghost, double max) {}

    /** A line of the forging record: its lang key and how well that step went (0..1). */
    public record Line(String key, double share) {}

    /** A gesture under way: which, its seed, the ticks so far, how far it has turned (radians), whether held, taps. */
    public record Seating(Gesture gesture, long seed, int ticks, double turned, boolean down, int held, int taps, boolean crossed) {}

    /**
     * Everything the screen shows.
     *
     * @param subtitle the piece's own name
     * @param fitsFor  the chosen slot's lang key (the "Fits:" heading)
     * @param source   the line under the parts (where they came from), or null
     * @param exact    numbers shown (a Test Butt in the room); bands only otherwise
     * @param strain   the strain dial's share (0..1), or NaN with no gauge in the room
     * @param lastSeat the last seat's score (0..1), or NaN before any
     */
    public record State(String subtitle, List<Line> record, String fitsFor, List<Cand> cands, Object source, List<Slot> slots,
                        List<Bar> bars, boolean exact, double strain, double lastSeat, Seating seating) {}

    private AssemblyView() {}

    // --- layout --------------------------------------------------------------------------------------

    /** The side columns' width. */
    public static int side(int sw) {
        return Math.max(84, Math.min(130, sw / 5));
    }

    /** The forging record, top left: {x, y, w, h}. */
    public static int[] recordBox(int sw, int sh) {
        return new int[]{6, 6, side(sw), 66};
    }

    /** The parts that fit, under the record: {x, y, w, h}. */
    public static int[] candsBox(int sw, int sh) {
        int[] r = recordBox(sw, sh);
        int y = r[1] + r[3] + 8;
        return new int[]{6, y, side(sw), sh - HINT - 6 - y};
    }

    /** Where the first part's row starts inside {@link #candsBox}, and each row's height. */
    public static final int CAND_TOP = 16, CAND_ROW = 24;

    /** How many part rows fit. */
    public static int candRows(int sw, int sh) {
        int[] b = candsBox(sw, sh);
        return Math.max(1, (b[3] - CAND_TOP - 14) / CAND_ROW);
    }

    /** Part row {@code i}'s box: {x, y, w, h}; the screen draws its icon at x+3, y+3. */
    public static int[] candRow(int sw, int sh, int i) {
        int[] b = candsBox(sw, sh);
        return new int[]{b[0] + 5, b[1] + CAND_TOP + i * CAND_ROW, b[2] - 10, CAND_ROW - 3};
    }

    /** The piece's numbers, right: {x, y, w, h}. */
    public static int[] pieceBox(int sw, int sh) {
        int w = side(sw);
        return new int[]{sw - w - 6, TOP, w, sh - HINT - 6 - TOP};
    }

    /** The stage between the columns, where the piece and its cards stand: {x, y, w, h}. */
    public static int[] stage(int sw, int sh) {
        int x0 = 6 + side(sw) + 8, x1 = sw - side(sw) - 6 - 8;
        return new int[]{x0, TOP, x1 - x0, sh - HINT - 28 - TOP};
    }

    /** Where the piece itself is drawn: the stage between the card rows, {x, y, w, h}. */
    public static int[] pieceArea(int sw, int sh) {
        int[] s = stage(sw, sh);
        return new int[]{s[0], s[1] + CARD_H + 4, s[2], s[3] - 2 * CARD_H - 8};
    }

    public static final int CARD_H = 24;

    /** Slot card {@code i} of {@code n}: the cards alternate above and below the piece, left to right. {x, y, w, h}. */
    public static int[] card(int sw, int sh, int i, int n) {
        int[] s = stage(sw, sh);
        int cols = Math.max(1, (n + 1) / 2), col = i / 2;
        int cw = s[2] / cols, w = Math.min(124, cw - 4);
        // the bottom row sits along a little, so lines from the two rows don't run on top of each other
        double off = i % 2 == 0 ? 0 : cw * 0.18;
        int x = (int) Math.round(s[0] + col * cw + (cw - w) / 2.0 + off);
        x = Math.max(s[0], Math.min(s[0] + s[2] - w, x));
        int y = i % 2 == 0 ? s[1] : s[1] + s[3] - CARD_H;
        return new int[]{x, y, w, CARD_H};
    }

    /** The seat meter: {x, y, w, h}. */
    public static int[] meter(int sw, int sh) {
        int[] s = stage(sw, sh);
        int w = 112;
        return new int[]{s[0] + (s[2] - w) / 2, s[1] + s[3] + 6, w, 16};
    }

    /** Hotspots spread along the piece when the model gives none: one per slot, {x, y}. */
    public static double[] spread(int sw, int sh, int i, int n) {
        int[] a = pieceArea(sw, sh);
        double t = (i + 0.5) / Math.max(1, n);
        return new double[]{a[0] + a[2] * (0.2 + 0.6 * t), a[1] + a[3] * (0.62 - 0.24 * t)};
    }

    // --- drawing -------------------------------------------------------------------------------------

    /**
     * The whole screen. {@code hotspots} holds each slot's point on the piece (screen px), and {@code seatAt} the point
     * the gesture rings (the slot being seated), or null.
     */
    public static void draw(Canvas c, int sw, int sh, State s, List<double[]> hotspots, double[] seatAt, double t) {
        title(c, sw, s.subtitle());
        record(c, recordBox(sw, sh), s.record());
        cands(c, sw, sh, s);
        piece(c, pieceBox(sw, sh), s);
        // leader lines first, so the cards sit over them
        int n = s.slots().size();
        for (int i = 0; i < n; i++) {
            if (i >= hotspots.size()) break;
            int[] b = card(sw, sh, i, n);
            double[] h = hotspots.get(i);
            Slot sl = s.slots().get(i);
            double fx = b[0] + b[2] / 2.0, fy = i % 2 == 0 ? b[1] + b[3] + 1 : b[1] - 1;
            int col = sl.selected() ? ForgeKit.GOOD : sl.hover() ? ForgeKit.BRASS_LIGHT : Px.alpha(ForgeKit.BRASS, 0.75);
            line(c, fx, fy, h[0], h[1], col);
            hotspot(c, h[0], h[1], sl.filled() != null, col);
        }
        for (int i = 0; i < n; i++) card(c, card(sw, sh, i, n), s.slots().get(i));
        meter(c, meter(sw, sh), s.lastSeat());
        if (s.seating() != null && seatAt != null) seating(c, seatAt[0], seatAt[1], 14, s.seating(), t);
        hints(c, sw, sh, s.seating());
    }

    /** The backdrop behind everything (the screen draws the piece over it): the room dimmed to a warm dark. */
    public static void backdrop(Canvas c, int sw, int sh) {
        c.fill(0, 0, sw, sh, 0x90100A06);
        Px.vignette(c, 0, 0, sw, sh, Math.min(sw, sh) / 4, 0xA0);
    }

    /**
     * What the piece stands on (drawn before it): the bench's oak top running back into the dark, and the vise, an iron
     * post with brass-capped jaws, under the middle of the piece.
     */
    public static void stand(Canvas c, int sw, int sh) {
        int[] a = pieceArea(sw, sh), s = stage(sw, sh);
        double cx = a[0] + a[2] / 2.0, top = a[1] + a[3] * 0.62, foot = s[1] + s[3] - 2;
        // the bench top: planks in perspective, widening toward the viewer
        int rows = 7;
        for (int i = 0; i < rows; i++) {
            double y0 = top + (foot - top) * i / rows, y1 = top + (foot - top) * (i + 1) / rows;
            double half0 = a[2] * (0.32 + 0.16 * i / rows), half1 = a[2] * (0.32 + 0.16 * (i + 1) / rows);
            int col = Px.mix(0xFF3A2414, 0xFF6A4628, (i + 1) / (double) rows);
            if (i % 2 == 1) col = Px.darker(col, 0.08);
            Px.poly(c, new double[]{cx - half0, cx + half0, cx + half1, cx - half1}, new double[]{y0, y0, y1, y1}, col);
            c.fill((int) (cx - half1), (int) y1 - 1, (int) (cx + half1), (int) y1, 0x30000000);
        }
        // the vise: base plate, post, and jaws reaching up to the piece
        double py = a[1] + a[3] * 0.5;
        Px.ellipse(c, cx, foot - 8, 26, 6, 0x60000000);
        c.fill((int) cx - 22, (int) foot - 14, (int) cx + 22, (int) foot - 6, 0xFF2A2C32);
        c.fill((int) cx - 22, (int) foot - 14, (int) cx + 22, (int) foot - 13, 0xFF4A4C52);
        c.fill((int) cx - 7, (int) py + 6, (int) cx + 7, (int) foot - 14, 0xFF34363C);
        c.fill((int) cx - 7, (int) py + 6, (int) cx - 5, (int) foot - 14, 0xFF4A4C52);
        c.fill((int) cx - 13, (int) py + 2, (int) cx - 2, (int) py + 10, 0xFF3A3C42);
        c.fill((int) cx + 2, (int) py + 2, (int) cx + 13, (int) py + 10, 0xFF3A3C42);
        c.fill((int) cx - 13, (int) py + 2, (int) cx - 2, (int) py + 4, ForgeKit.BRASS);
        c.fill((int) cx + 2, (int) py + 2, (int) cx + 13, (int) py + 4, ForgeKit.BRASS);
    }

    private static void title(Canvas c, int sw, String subtitle) {
        int w = Math.min(220, sw - 2 * side(sw) - 40), x = (sw - w) / 2, y = 4;
        ForgeFrame.window(c::fill, x, y, w, 26, 3307);
        String key = "block.relicforge.fitters_bench";
        int tw = (int) (c.width(key) * 1.25);
        c.scaled(key, x + (w - tw) / 2f, y + 4, 1.25f, ForgeKit.BRASS_LIGHT);
        if (subtitle != null) {
            String sub = Canvas.literal(subtitle);
            int sw2 = (int) (c.width(sub) * 0.7);
            c.scaled(sub, x + (w - sw2) / 2f, y + 17, 0.7f, ForgeKit.MUTED);
        }
    }

    private static void record(Canvas c, int[] b, List<Line> lines) {
        ForgeFrame.window(c::fill, b[0], b[1], b[2], b[3], 911);
        c.scaled("screen.relicforge.bench.record", b[0] + 6, b[1] + 6, 0.75f, ForgeKit.BRASS_LIGHT);
        int y = b[1] + 17, barX = b[0] + b[2] * 11 / 20, barW = b[2] - (barX - b[0]) - 7;
        for (Line l : lines) {
            if (y > b[1] + b[3] - 10) break;
            c.scaled(l.key(), b[0] + 6, y, 0.65f, ForgeKit.TEXT);
            ForgeFrame.bar(c::fill, barX, y + 1, barW, 3, l.share(), 0xFFD8C8B0, 0xFFA89878);
            y += 9;
        }
    }

    private static void cands(Canvas c, int sw, int sh, State s) {
        int[] b = candsBox(sw, sh);
        ForgeFrame.window(c::fill, b[0], b[1], b[2], b[3], 1733);
        if (s.fitsFor() != null) {
            c.scaled("screen.relicforge.bench.fits", b[0] + 6, b[1] + 6, 0.75f, ForgeKit.BRASS_LIGHT, c.words(s.fitsFor()));
        }
        int rows = candRows(sw, sh);
        for (int i = 0; i < Math.min(rows, s.cands().size()); i++) {
            Cand cd = s.cands().get(i);
            int[] r = candRow(sw, sh, i);
            int face = cd.hover() && cd.fits() ? 0xFF4A3828 : 0xFF2A2018;
            c.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, cd.hover() && cd.fits() ? ForgeKit.BRASS_LIGHT : ForgeKit.EDGE);
            c.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], face);
            c.fill(r[0], r[1], r[0] + r[2], r[1] + 1, 0x18FFFFFF);
            Px.sunk(c, r[0] + 2, r[1] + 2, 18, 18, 0xFF140E0A);
            int ink = cd.fits() ? ForgeKit.TEXT : ForgeKit.SpatialCore.LABEL_OFF;
            c.clip(r[0] + 22, r[1], r[2] - 24, r[3]);
            c.scaled("screen.relicforge.bench.name", r[0] + 23, r[1] + 3, 0.7f, ink, cd.name());
            if (cd.sub() != null) c.scaled("screen.relicforge.bench.name", r[0] + 23, r[1] + 12, 0.6f,
                    cd.fits() ? ForgeKit.MUTED : ForgeKit.SpatialCore.LABEL_OFF, cd.sub());
            c.unclip();
            if (!cd.fits()) c.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0x80100B08);
        }
        if (s.cands().isEmpty()) c.scaled("screen.relicforge.bench.none", b[0] + 7, b[1] + CAND_TOP + 2, 0.65f, ForgeKit.MUTED);
        if (s.source() != null) c.scaled("screen.relicforge.bench.name", b[0] + 7, b[1] + b[3] - 12, 0.6f, ForgeKit.MUTED, s.source());
    }

    private static void piece(Canvas c, int[] b, State s) {
        ForgeFrame.window(c::fill, b[0], b[1], b[2], b[3], 4421);
        c.scaled("screen.relicforge.bench.piece", b[0] + 6, b[1] + 6, 0.75f, ForgeKit.BRASS_LIGHT);
        int y = b[1] + 18, x = b[0] + 6, w = b[2] - 12;
        double r = Math.min(20, w / 2.8);
        int dial = Double.isNaN(s.strain()) ? 0 : (int) (2 * r + 22);
        for (Bar bar : s.bars()) {
            if (y > b[1] + b[3] - dial - 16) break;
            bar(c, x, y, w, bar, s.exact());
            y += 17;
        }
        if (dial > 0) {
            int dy = b[1] + b[3] - dial;
            c.scaled("screen.relicforge.bench.strain", x, dy, 0.65f, ForgeKit.MUTED);
            double cx = b[0] + b[2] / 2.0, cy = b[1] + b[3] - r - 8;
            Gauges.dial(c, cx, cy, r, Math.PI, 2 * Math.PI, s.strain(),
                    new double[][]{{0, 0.7, 0xFF3A3428}, {0.7, 0.88, 0xFF8A6A2A}, {0.88, 1, 0xFF9A3028}});
        }
    }

    /** A number with a brass-framed bar under it, and a ghost for the part under the cursor (green if better). */
    private static void bar(Canvas c, int x, int y, int w, Bar b, boolean exact) {
        c.scaled("screen.relicforge.bench.stat." + b.key(), x, y, 0.65f, ForgeKit.TEXT);
        boolean ghosting = !Double.isNaN(b.ghost()) && Math.abs(b.ghost() - b.now()) > 1e-9;
        double v = ghosting ? b.ghost() : b.now();
        boolean low = LOWER_BETTER.contains(b.key());
        int better = ForgeKit.FREE, worse = ForgeKit.NOT_COUNTING;
        int vc = !ghosting ? ForgeKit.BRASS_LIGHT : (b.ghost() > b.now()) != low ? better : worse;
        if (exact) {
            String num = Canvas.literal(num(v) + UNITS.getOrDefault(b.key(), ""));
            c.scaled(num, x + w - c.width(num) * 0.65f, y, 0.65f, vc);
        }
        int yy = y + 8, bh = 4;
        c.fill(x - 1, yy - 1, x + w + 1, yy + bh + 1, ForgeKit.BRASS_DARK);
        c.fill(x, yy, x + w, yy + bh, 0xFF120D09);
        double max = Math.max(1e-6, b.max());
        int now = (int) Math.round(w * Math.max(0, Math.min(1, b.now() / max)));
        int gh = ghosting ? (int) Math.round(w * Math.max(0, Math.min(1, b.ghost() / max))) : now;
        int base = Math.min(now, gh);
        c.fill(x, yy, x + base, yy + bh, 0xFFD8C8B0);
        c.fill(x, yy, x + base, yy + 1, 0xFFF0E6D2);
        if (gh > now) c.fill(x + now, yy, x + gh, yy + bh, low ? worse : better);
        else if (gh < now) c.fill(x + gh, yy, x + now, yy + bh, low ? better : worse);
        // Without a Test Butt the bars read in rough quarters only (Q: Test Butt).
        if (!exact) for (int k = 1; k < 4; k++) c.fill(x + w * k / 4, yy, x + w * k / 4 + 1, yy + bh, 0xC0120D09);
    }

    /** Stats where less is better: a part that lowers them shows green. */
    static final java.util.Set<String> LOWER_BETTER = java.util.Set.of("spread", "recoil");

    /** What the numbers count in, after the number (blocks, degrees, shots a second, times). */
    static final java.util.Map<String, String> UNITS = java.util.Map.of(
            "range", "m", "spread", "\u00b0", "cone", "\u00b0", "rate", "/s", "zoom", "x", "potency", "x", "tank", "mB");

    private static String num(double v) {
        if (Math.abs(v) >= 100) return String.valueOf(Math.round(v));
        if (Math.abs(v) >= 10) return String.valueOf(Math.round(v * 10) / 10.0);
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private static void card(Canvas c, int[] b, Slot sl) {
        int x = b[0], y = b[1], w = b[2], h = b[3];
        int edge = sl.selected() ? ForgeKit.GOOD : sl.hover() ? ForgeKit.BRASS_LIGHT : ForgeKit.EDGE;
        c.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x60000000);
        if (sl.selected()) c.fill(x - 2, y - 2, x + w + 2, y + h + 2, Px.alpha(ForgeKit.GOOD, 0.35));
        c.fill(x - 1, y - 1, x + w + 1, y + h + 1, edge);
        c.fill(x, y, x + w, y + h, 0xF2201710);
        ForgeFrame.outline(c::fill, x + 1, y + 1, w - 2, h - 2, ForgeKit.BRASS_DARK);
        // a narrow card drops its icon well so the slot's name and the part's name keep the room
        boolean well = w >= 72;
        int tx = well ? x + 24 : x + 4;
        if (well) Px.sunk(c, x + 3, y + 3, 18, 18, 0xFF140E0A);
        c.clip(tx - 1, y + 2, x + w - 7 - (tx - 1), h - 4);
        c.scaled(sl.label(), tx, y + 4, 0.6f, ForgeKit.BRASS_LIGHT);
        if (sl.filled() != null) c.scaled("screen.relicforge.bench.name", tx, y + 13, 0.65f, ForgeKit.TEXT, sl.filled());
        else c.scaled("screen.relicforge.bench.empty", tx, y + 13, 0.65f, ForgeKit.MUTED);
        c.unclip();
        // the seat, as a small lamp in the corner: green snug, amber fair, red loose; brass when set before the bench
        if (sl.filled() != null) c.fill(x + w - 6, y + 3, x + w - 3, y + 6, seatColour(sl.seat()));
        if (sl.locked()) c.fill(x + w - 6, y + h - 6, x + w - 3, y + h - 3, ForgeKit.BRASS_DARK);
    }

    private static int seatColour(String seat) {
        return switch (seat) {
            case "snug" -> ForgeKit.GOOD;
            case "fair" -> ForgeKit.WARN;
            case "loose" -> ForgeKit.BAD;
            default -> ForgeKit.BRASS;
        };
    }

    private static void hotspot(Canvas c, double x, double y, boolean filled, int col) {
        int ix = (int) Math.round(x), iy = (int) Math.round(y);
        c.fill(ix - 3, iy - 3, ix + 3, iy + 3, ForgeKit.EDGE);
        c.fill(ix - 2, iy - 2, ix + 2, iy + 2, col);
        c.fill(ix - 1, iy - 1, ix + 1, iy + 1, filled ? 0xFF1C140E : 0xFF6A5030);
    }

    private static void line(Canvas c, double x0, double y0, double x1, double y1, int col) {
        int n = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= n; i++) {
            double k = n == 0 ? 0 : i / (double) n;
            int x = (int) Math.round(x0 + (x1 - x0) * k), y = (int) Math.round(y0 + (y1 - y0) * k);
            c.fill(x, y, x + 1, y + 1, col);
        }
    }

    /** The seat meter: loose, fair and snug bands, and a pointer at the last seat's score. */
    private static void meter(Canvas c, int[] b, double last) {
        ForgeFrame.plaque(c::fill, b[0], b[1], b[2], b[3] + 4, ForgeKit.BRASS_DARK);
        int x = b[0] + 5, w = b[2] - 10, y = b[1] + 5;
        double[][] zones = {{0, 0.4, ForgeKit.BAD}, {0.4, 0.75, ForgeKit.WARN}, {0.75, 1, ForgeKit.GOOD}};
        String[] keys = {"loose", "fair", "snug"};
        for (int i = 0; i < 3; i++) {
            int x0 = x + (int) Math.round(w * zones[i][0]), x1 = x + (int) Math.round(w * zones[i][1]);
            int col = (int) (long) zones[i][2];
            c.fill(x0 + 1, y, x1 - 1, y + 3, Double.isNaN(last) ? Px.darker(col, 0.5) : col);
            String key = "screen.relicforge.bench.seat." + keys[i];
            c.scaled(key, (x0 + x1) / 2f - c.width(key) * 0.3f, y + 7, 0.6f, ForgeKit.MUTED);
        }
        if (!Double.isNaN(last)) {
            int px = x + (int) Math.round(w * Math.max(0, Math.min(1, last)));
            for (int k = 0; k < 4; k++) c.fill(px - 3 + k, y - 4 + k, px + 4 - k, y - 3 + k, 0xFFF0E6D2);
        }
    }

    private static void hints(Canvas c, int sw, int sh, Seating seating) {
        int y = sh - HINT;
        c.fill(0, y, sw, sh, 0xE0100B08);
        c.fill(0, y, sw, y + 1, ForgeKit.BRASS_DARK);
        int x = 6;
        String[][] keys = seating == null
                ? new String[][]{{"click", "click"}, {"right", "right"}, {"drag", "drag"}}
                : new String[][]{{gestureKey(seating.gesture()), "gesture." + seating.gesture().name().toLowerCase(java.util.Locale.ROOT)}, {"esc", "esc"}};
        for (String[] k : keys) {
            x += Gauges.key(c, "screen.relicforge.bench.key." + k[0], x, y + 1, false) + 4;
            String hint = "screen.relicforge.bench.hint." + k[1];
            c.scaled(hint, x, y + 4, 0.7f, ForgeKit.TEXT);
            x += (int) (c.width(hint) * 0.7f) + 12;
        }
    }

    private static String gestureKey(Gesture g) {
        return switch (g) {
            case THREAD, WIND -> "circle";
            case PRESS, BUCKLE -> "hold";
            default -> "tap";
        };
    }

    /** A gesture's gauge, ringing the part being seated. */
    private static void seating(Canvas c, double cx, double cy, double r, Seating st, double t) {
        SeatGame.Setup set = SeatGame.Setup.of(st.seed());
        Px.disc(c, cx, cy, r + 4, 0x90100B08);
        switch (st.gesture()) {
            case THREAD, WIND -> {
                // A ring that fills as the hand circles; red past the turn it wanted, or where the thread crossed.
                double target = st.gesture() == Gesture.THREAD ? 3 * Math.PI : 4 * Math.PI;
                double share = Math.min(1.25, st.turned() / target);
                Px.annulus(c, cx, cy, r, r + 3, 0xFF2A2018);
                if (share > 0) Px.arc(c, cx, cy, r, r + 3, -Math.PI / 2, -Math.PI / 2 + 2 * Math.PI * Math.min(1, share),
                        st.crossed() ? ForgeKit.BAD : ForgeKit.GOOD);
                if (share > 1) Px.arc(c, cx, cy, r - 3, r - 1, -Math.PI / 2, -Math.PI / 2 + 2 * Math.PI * (share - 1), ForgeKit.BAD);
                double a = -Math.PI / 2 + st.turned();
                Px.disc(c, cx + Math.cos(a) * (r + 1.5), cy + Math.sin(a) * (r + 1.5), 2.5, st.down() ? 0xFFF0E6D2 : ForgeKit.BRASS_DARK);
            }
            case PRESS, BUCKLE -> {
                // A slide beside the part: it rides down toward its stop; held past the stop it glows as it binds.
                int x = (int) (cx + r + 6), y0 = (int) (cy - r), y1 = (int) (cy + r);
                c.fill(x - 3, y0 - 2, x + 4, y1 + 2, ForgeKit.EDGE);
                c.fill(x - 2, y0, x + 3, y1, 0xFF0E0C0A);
                double depth = Math.min(1, st.held() / (double) set.bottom());
                int py = (int) Math.round(y0 + (y1 - y0) * depth);
                int over = Math.max(0, st.held() - set.bottom());
                c.fill(x - 5, py - 2, x + 6, py + 2, over > 0 ? Px.mix(ForgeKit.BRASS, ForgeKit.BAD, Math.min(1, over / 8.0)) : ForgeKit.BRASS);
                c.fill(x - 7, y1 - 1, x + 8, y1 + 1, ForgeKit.GOOD); // the stop
                Px.annulus(c, cx, cy, r, r + 2, Px.mix(0xFF2A2018, ForgeKit.GOOD, depth));
            }
            case PIN, SET, PEEN -> {
                // A level under the part: the bubble swings with the rocking work; tap as it crosses the middle.
                Px.annulus(c, cx, cy, r, r + 2, 0xFF2A2018);
                int w = (int) (r * 2.4), x0 = (int) (cx - w / 2.0), y = (int) (cy + r + 8);
                c.fill(x0 - 2, y - 4, x0 + w + 2, y + 4, ForgeKit.EDGE);
                c.fill(x0, y - 2, x0 + w, y + 2, 0xFF2A3A2A);
                c.fill((int) cx - 1, y - 3, (int) cx + 1, y + 3, ForgeKit.BRASS_LIGHT);
                double tilt = set.tilt(st.ticks());
                Px.disc(c, cx + tilt * (w / 2.0 - 3), y, 2, 0xFFE8F0D0);
                if (st.gesture() == Gesture.PEEN) {
                    for (int k = 0; k < 3; k++) c.fill((int) cx - 9 + k * 7, y + 6, (int) cx - 5 + k * 7, y + 9,
                            k < st.taps() ? ForgeKit.BRASS_LIGHT : 0xFF3A3028);
                }
            }
        }
        // the time left, as a thin arc inside the ring
        double left = 1 - st.ticks() / (double) SeatGame.TICKS;
        if (left > 0) Px.arc(c, cx, cy, r - 5, r - 4, -Math.PI / 2, -Math.PI / 2 + 2 * Math.PI * left, Px.alpha(ForgeKit.BRASS, 0.6));
    }
}
