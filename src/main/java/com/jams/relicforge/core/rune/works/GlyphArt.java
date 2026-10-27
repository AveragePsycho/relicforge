package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * How a writ-language glyph is drawn on a page (design automation/writ-language, the arcane look): a dark inset disc in a
 * brass ring with a soft halo, ticks round it by kind (six dots for a verb, a sunburst for a seal), and the glyph's stroke
 * as a thin bright thread with a glow under it and a bead where the stroke begins. Given as plain shapes so the game's
 * panel and the offline previews draw the same thing. Pure.
 */
public final class GlyphArt {
    private GlyphArt() {}

    /** A drawn shape, in page units. */
    public sealed interface Prim permits Line, Disc, Annulus {}

    /** A straight line {@code width} wide with round ends. */
    public record Line(double x0, double y0, double x1, double y1, double width, int argb) implements Prim {}

    /** A filled circle. */
    public record Disc(double cx, double cy, double r, int argb) implements Prim {}

    /** A ring from radius {@code r0} to {@code r1}. */
    public record Annulus(double cx, double cy, double r0, double r1, int argb) implements Prim {}

    /** The dark of a cartouche's inset disc. */
    public static final int INSET = 0xE0120D08;
    /** How far a cell's glyph sits in from its cell's edges (a share of the cell). */
    public static final double INSET_FIT = 0.26;

    /**
     * A cell's glyph in its cartouche, the cell's corner at ({@code x}, {@code y}) and {@code span} wide. {@code look}: s a
     * seal, v a verb, m a mark, n a numeral, d cracked, x one the frame can't read; {@code colour} the module's.
     */
    public static List<Prim> cartouche(char look, Stroke st, double x, double y, double span, int colour) {
        return cartouche(look, st, x, y, span, colour, 1);
    }

    /** {@link #cartouche} with only {@code part} (0 to 1) of the glyph's stroke drawn yet, as while it's being cut. */
    public static List<Prim> cartouche(char look, Stroke st, double x, double y, double span, int colour, double part) {
        boolean live = look != 'x' && look != 'd';
        List<Prim> out = frame(look, x, y, span, ring(look, colour));
        out.addAll(glyph(st, x, y, span, INSET_FIT, live ? colour : ring(look, colour) & 0xFFFFFF, live, part));
        return out;
    }

    /** The ring colour {@link #cartouche} gives {@code look}. */
    static int ring(char look, int colour) {
        return look == 'x' ? 0xFF6E665A : look == 'd' ? 0xFF8E3A2A : 0xFF000000 | colour;
    }

    /**
     * A cartouche without its glyph, its ring and ticks in {@code ring} (ARGB): the inset, the halo (a live one's), the
     * ring, the ticks, a cracked one's crack. The world draws the glyph as its own groove inside it (client.rune.ClientWrits).
     */
    public static List<Prim> frame(char look, double x, double y, double span, int ring) {
        List<Prim> out = new ArrayList<>();
        double cx = x + span / 2, cy = y + span / 2;
        boolean live = look != 'x' && look != 'd';
        double w = Math.max(0.6, span * 0.03);
        frame(out, look, cx, cy, span, w, ring, live);
        return out;
    }

    /** {@link #frame} with its line width given (the world's spans are a block or less, far under the page's floor of 0.6). */
    public static List<Prim> frame(char look, double x, double y, double span, int ring, double w) {
        List<Prim> out = new ArrayList<>();
        frame(out, look, x + span / 2, y + span / 2, span, w, ring, look != 'x' && look != 'd');
        return out;
    }

    private static void frame(List<Prim> out, char look, double cx, double cy, double span, double w, int ring, boolean live) {
        switch (look) {
            case 'm' -> {
                polygon(out, cx, cy, span * 0.44, 6, Math.PI / 6, span * 0.37, w, ring, live);
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI / 6 + i * Math.PI / 3;
                    out.add(new Disc(cx + Math.cos(a) * span * 0.50, cy + Math.sin(a) * span * 0.50, span * 0.02, alpha(ring, 0xB0)));
                }
            }
            case 'n' -> polygon(out, cx, cy, span * 0.50, 4, Math.PI / 4, span * 0.34, w, ring, live);
            default -> {
                out.add(new Disc(cx, cy, span * 0.42, INSET));
                if (live) out.add(new Annulus(cx, cy, span * 0.40, span * 0.48, alpha(ring, 0x30)));
                out.add(new Annulus(cx, cy, span * 0.42 - w / 2, span * 0.42 + w / 2, ring));
                if (look == 's') {
                    out.add(new Annulus(cx, cy, span * 0.355 - w * 0.35, span * 0.355 + w * 0.35, alpha(ring, 0xC0)));
                    for (int i = 0; i < 12; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 6;
                        out.add(new Line(cx + Math.cos(a) * span * 0.465, cy + Math.sin(a) * span * 0.465,
                                cx + Math.cos(a) * span * 0.52, cy + Math.sin(a) * span * 0.52, w * 0.8, alpha(ring, 0xD0)));
                    }
                } else {
                    for (int i = 0; i < 6; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 3;
                        out.add(new Disc(cx + Math.cos(a) * span * 0.485, cy + Math.sin(a) * span * 0.485, span * 0.018, alpha(ring, 0xB0)));
                    }
                }
                if (look == 'd') {
                    // A crack across the disc.
                    out.add(new Line(cx - span * 0.22, cy - span * 0.30, cx - span * 0.04, cy - span * 0.02, w, 0xFF8E3A2A));
                    out.add(new Line(cx - span * 0.04, cy - span * 0.02, cx + span * 0.08, cy + span * 0.04, w, 0xFF8E3A2A));
                    out.add(new Line(cx + span * 0.08, cy + span * 0.04, cx + span * 0.24, cy + span * 0.30, w, 0xFF8E3A2A));
                }
            }
        }
    }

    /**
     * A glyph's stroke on its own, in a {@code span} square at ({@code x}, {@code y}), {@code inset} in from its edges: a
     * glow (when {@code glow}), the thread, and a bead where it starts.
     */
    public static List<Prim> glyph(Stroke st, double x, double y, double span, double inset, int colour, boolean glow) {
        return glyph(st, x, y, span, inset, colour, glow, 1);
    }

    /** {@link #glyph} with only {@code part} of its stroke drawn. */
    public static List<Prim> glyph(Stroke st, double x, double y, double span, double inset, int colour, boolean glow, double part) {
        List<Prim> out = new ArrayList<>();
        if (st == null || st.points().isEmpty()) return out;
        double[] fit = WritPage.fit(st, inset);
        List<double[]> pts = new ArrayList<>();
        for (Hex h : st.points()) {
            double[] uv = Slate.uv(h);
            pts.add(new double[] {x + (fit[0] + uv[0] * fit[2]) * span, y + (fit[1] + uv[1] * fit[2]) * span});
        }
        pts = upTo(pts, part);
        int core = 0xFF000000 | lighten(colour, 0.2);
        double w = Math.max(0.8, span * 0.042);
        if (glow) for (int i = 0; i + 1 < pts.size(); i++) out.add(line(pts.get(i), pts.get(i + 1), w * 3, alpha(colour, 0x38)));
        for (int i = 0; i + 1 < pts.size(); i++) out.add(line(pts.get(i), pts.get(i + 1), w, core));
        double[] first = pts.get(0);
        out.add(new Disc(first[0], first[1], w * 1.5, glow ? 0xFFFFF2D8 : core));
        return out;
    }

    /** The polyline {@code pts} cut short to {@code part} of its segments. */
    static List<double[]> upTo(List<double[]> pts, double part) {
        if (part >= 1 || pts.size() < 2) return pts;
        double upto = Math.max(0, part) * (pts.size() - 1);
        List<double[]> out = new ArrayList<>();
        out.add(pts.get(0));
        for (int k = 0; k + 1 < pts.size() && k < upto; k++) {
            double f = Math.min(1, upto - k);
            double[] a = pts.get(k), b = pts.get(k + 1);
            out.add(new double[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f});
        }
        return out;
    }

    /** Where {@link #upTo} ends: the tip of a stroke being cut (the awl's point). */
    public static double[] tip(Stroke st, double x, double y, double span, double part) {
        double[] fit = WritPage.fit(st, INSET_FIT);
        List<double[]> pts = new ArrayList<>();
        for (Hex h : st.points()) {
            double[] uv = Slate.uv(h);
            pts.add(new double[] {x + (fit[0] + uv[0] * fit[2]) * span, y + (fit[1] + uv[1] * fit[2]) * span});
        }
        List<double[]> cut = upTo(pts, part);
        return cut.get(cut.size() - 1);
    }

    private static Line line(double[] a, double[] b, double w, int argb) {
        return new Line(a[0], a[1], b[0], b[1], w, argb);
    }

    /** A polygon cartouche: its inset filled, its halo, its edges. */
    private static void polygon(List<Prim> out, double cx, double cy, double r, int sides, double turn, double inset, double w, int colour, boolean live) {
        out.add(new Disc(cx, cy, inset, INSET));
        for (int i = 0; i < sides; i++) {
            double a0 = turn + i * Math.PI * 2 / sides, a1 = turn + (i + 1) * Math.PI * 2 / sides;
            double x0 = cx + Math.cos(a0) * r, y0 = cy + Math.sin(a0) * r, x1 = cx + Math.cos(a1) * r, y1 = cy + Math.sin(a1) * r;
            if (live) out.add(new Line(x0, y0, x1, y1, w * 3, alpha(colour, 0x30)));
            out.add(new Line(x0, y0, x1, y1, w, colour));
        }
    }

    /** The writ page's parchment, its sepia rules, and the red of bare wiring (a path with no flask). */
    public static final int PARCHMENT = 0xE6D8B8, SEPIA = 0x7A6448, WIRE = 0xB02A2A;

    /**
     * The faint compass rose under a writ page's wall (preview p2), centred on ({@code cx}, {@code cy}) and {@code r} across:
     * three rings, a ring of ticks with every fourth long, and the four points.
     */
    public static List<Prim> compass(double cx, double cy, double r, int argb) {
        List<Prim> out = new ArrayList<>();
        double w = Math.max(0.5, r * 0.006);
        for (double k : new double[] {1, 0.93, 0.42}) out.add(new Annulus(cx, cy, r * k - w / 2, r * k + w / 2, argb));
        for (int i = 0; i < 64; i++) {
            double a = i * Math.PI / 32, in = i % 4 == 0 ? 0.86 : 0.9;
            out.add(new Line(cx + Math.cos(a) * r * in, cy + Math.sin(a) * r * in, cx + Math.cos(a) * r * 0.93, cy + Math.sin(a) * r * 0.93, w, argb));
        }
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2;
            out.add(new Line(cx + Math.cos(a) * r * 0.42, cy + Math.sin(a) * r * 0.42, cx + Math.cos(a) * r * 0.86, cy + Math.sin(a) * r * 0.86, w, argb));
        }
        return out;
    }

    public static int alpha(int rgb, int a) {
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** {@code rgb} moved {@code t} of the way to white. */
    public static int lighten(int rgb, double t) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        r += (int) ((255 - r) * t);
        g += (int) ((255 - g) * t);
        b += (int) ((255 - b) * t);
        return (r << 16) | (g << 8) | b;
    }
}
