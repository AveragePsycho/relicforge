package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;

/**
 * The smith's tools, drawn turned to any angle (minigame visual pass): each is a few {@link Px#bar}s, lit along one
 * edge and shaded along the other, so a hammer swinging on its spring, tongs tipping a crucible or a file drawn across
 * a blade all read as solid things with weight. Angles are radians, 0 pointing right, growing clockwise on screen.
 */
public final class Tools {
    private Tools() {}

    static final int HANDLE = 0xFF7A5232, HANDLE_DARK = 0xFF4A3018, STEEL = 0xFF8C9098, STEEL_LIGHT = 0xFFD8DCE4, STEEL_DARK = 0xFF3C4048;

    /** A handle from the grip at ({@code x, y}) out {@code len} along {@code angle}, with grain and a wrapped grip. */
    public static void handle(Canvas c, double x, double y, double angle, double len, double half) {
        Px.bar(c, x, y, angle, 0, len, half + 1, 0xFF1A120C);
        Px.bar(c, x, y, angle, 0, len, -half, half, HANDLE);
        Px.bar(c, x, y, angle, 0, len, -half, -half + 1, Px.lighter(HANDLE, 0.25));
        Px.bar(c, x, y, angle, 0, len, half - 1, half, HANDLE_DARK);
        // A leather wrap at the grip.
        for (int i = 0; i < 3; i++) Px.bar(c, x, y, angle, 3 + i * 3, 4 + i * 3, half + 0.5, 0xFF3A2414);
    }

    /**
     * A hammer held at the grip ({@code x, y}), its shaft along {@code angle}. A heavy (sledge) head is broad and dark;
     * a light one narrow and bright. {@code hot} 0 to 1 tints the face as it strikes hot metal.
     */
    public static void hammer(Canvas c, double x, double y, double angle, double len, boolean heavy, double hot) {
        handle(c, x, y, angle, len, heavy ? 1.6 : 1.2);
        double hw = heavy ? 7 : 4.5, hd = heavy ? 4.5 : 3;
        double hx = x + Math.cos(angle) * len, hy = y + Math.sin(angle) * len;
        double across = angle + Math.PI / 2;
        // The head lies across the shaft: a block from -hw to +hw along "across", hd thick along the shaft.
        Px.bar(c, hx, hy, across, -hw - 1, hw + 1, -hd - 1, hd + 1, 0xFF101114);
        int face = heavy ? 0xFF5A5E66 : STEEL;
        Px.bar(c, hx, hy, across, -hw, hw, -hd, hd, face);
        Px.bar(c, hx, hy, across, -hw, hw, -hd, -hd + 1, Px.lighter(face, 0.45));
        Px.bar(c, hx, hy, across, -hw, hw, hd - 1, hd, Px.darker(face, 0.4));
        // The striking face, toward +across.
        Px.bar(c, hx, hy, across, hw - 1.2, hw, -hd, hd, Px.mix(STEEL_LIGHT, 0xFFFF9A40, hot));
        if (!heavy) Px.bar(c, hx, hy, across, -hw - 2, -hw, -1, 1, face); // the peen
    }

    /**
     * A hammer of a given head size ({@code hw} half its length across the shaft, {@code hd} half its depth along it),
     * its striking face toward {@code faceSign} (+1 the left of the shaft as it points, -1 the right).
     */
    public static void hammer(Canvas c, double x, double y, double angle, double len, double hw, double hd, int faceSign, double hot, boolean dark) {
        handle(c, x, y, angle, len, hw > 8 ? 2 : 1.5);
        double hx = x + Math.cos(angle) * len, hy = y + Math.sin(angle) * len;
        double across = angle + faceSign * Math.PI / 2;
        Px.bar(c, hx, hy, across, -hw - 1, hw + 1, -hd - 1, hd + 1, 0xFF101114);
        int face = dark ? 0xFF4A4E56 : STEEL;
        Px.bar(c, hx, hy, across, -hw, hw, -hd, hd, face);
        // Lit on the side toward the light (up-left), shaded on the other, a band where the eye goes through.
        double litSide = Math.sin(across) * faceSign > 0 ? -1 : 1;
        Px.bar(c, hx, hy, across, -hw, hw, litSide * hd, litSide * (hd - 1.5), Px.lighter(face, 0.45));
        Px.bar(c, hx, hy, across, -hw, hw, -litSide * hd, -litSide * (hd - 1.5), Px.darker(face, 0.45));
        Px.bar(c, hx, hy, across, -2, 2, -hd, hd, Px.darker(face, 0.2));
        Px.bar(c, hx, hy, across, hw - 1.5, hw, -hd, hd, Px.mix(STEEL_LIGHT, 0xFFFF9A40, hot));
        Px.bar(c, hx, hy, across, -hw, -hw + 1.5, -hd + 1, hd - 1, Px.darker(face, 0.1));
    }

    /** Where a hammer's striking face is, for a grip, angle and shaft length (so sparks start at the blow). */
    public static double[] hammerFace(double x, double y, double angle, double len, boolean heavy) {
        double hw = heavy ? 7 : 4.5, across = angle + Math.PI / 2;
        double hx = x + Math.cos(angle) * len, hy = y + Math.sin(angle) * len;
        return new double[] {hx + Math.cos(across) * hw, hy + Math.sin(across) * hw};
    }

    /** Tongs: two iron arms from the hinge at ({@code x, y}) toward {@code angle}, jaws {@code open} pixels apart. */
    public static void tongs(Canvas c, double x, double y, double angle, double len, double open) {
        double spread = Math.atan2(open / 2, len);
        for (int s = -1; s <= 1; s += 2) {
            double a = angle + s * spread;
            Px.bar(c, x, y, a, -len * 0.9, len, 1.6, 0xFF101114);
            Px.bar(c, x, y, a, -len * 0.9, len, 0.9, 0xFF4A4E56);
            Px.bar(c, x, y, a, -len * 0.9, len, -0.9, -0.2, 0xFF8A8E96);
        }
        Px.disc(c, x, y, 2, 0xFF2A2C30);
        Px.disc(c, x - 0.5, y - 0.5, 0.8, 0xFFA0A4AC);
    }

    /** A rivet-headed iron frame bar between two points (rails, stands, axles). */
    public static void rod(Canvas c, double x0, double y0, double x1, double y1, double r, int colour) {
        Px.capsule(c, x0, y0, x1, y1, r + 1, 0xFF101114);
        Px.capsule(c, x0, y0, x1, y1, r, colour);
        double a = Math.atan2(y1 - y0, x1 - x0), len = Math.hypot(x1 - x0, y1 - y0);
        Px.bar(c, x0, y0, a, 0, len, -r, -r + 1, Px.lighter(colour, 0.4));
    }

    /**
     * A crucible (a clay pot with a pouring lip on its right) standing at ({@code x, y}) = its base centre, tipped
     * {@code tilt} radians clockwise about its base. Returns where its lip is, so a pour can run from there.
     */
    public static double[] crucible(Canvas c, double x, double y, double tilt, double w, double h, double fill, int liquid) {
        // Outline: a tapering pot, base narrower than the rim, lip on the right of the rim.
        double bw = w * 0.7;
        double[][] shape = {{-bw / 2, 0}, {bw / 2, 0}, {w / 2, -h}, {w / 2 + 3, -h - 1}, {w / 2 + 1, -h - 3}, {-w / 2, -h}};
        double cos = Math.cos(tilt), sin = Math.sin(tilt);
        double[] xs = new double[shape.length], ys = new double[shape.length];
        for (int i = 0; i < shape.length; i++) {
            xs[i] = x + shape[i][0] * cos - shape[i][1] * sin;
            ys[i] = y + shape[i][0] * sin + shape[i][1] * cos;
        }
        double[] ox = new double[xs.length], oy = new double[ys.length];
        for (int i = 0; i < xs.length; i++) {
            double cx = xs[i] - x, cy = ys[i] - (y - h / 2);
            double d = Math.max(0.01, Math.hypot(cx, cy));
            ox[i] = xs[i] + cx / d * 1.2;
            oy[i] = ys[i] + cy / d * 1.2;
        }
        Px.poly(c, ox, oy, 0xFF140C08);
        Px.poly(c, xs, ys, 0xFF8A5A3A);
        // Shade the far side of the pot and band it, so it reads round.
        Px.bar(c, x, y, tilt - Math.PI / 2, 1, h * 0.95, -bw / 2 + 1, -bw / 2 + 4, 0x30FFFFFF);
        Px.bar(c, x, y, tilt - Math.PI / 2, 1, h * 0.95, bw / 2 - 5, bw / 2 - 1, 0x40000000);
        Px.bar(c, x, y, tilt - Math.PI / 2, h * 0.45, h * 0.55, -w / 2, w / 2, 0x30000000);
        // The molten metal inside, level with the world (it stays flat as the pot tips).
        if (fill > 0) {
            double level = -h * Math.min(0.92, fill);
            double ly = y + level * cos;
            for (int yy = (int) Math.ceil(ly); yy < (int) Math.ceil(y); yy++) {
                double[] span = span(xs, ys, yy + 0.5);
                if (span == null) continue;
                int x0 = (int) Math.round(span[0] + 2), x1 = (int) Math.round(span[1] - 2);
                if (x1 > x0) c.fill(x0, yy, x1, yy + 1, yy == (int) Math.ceil(ly) ? Px.lighter(liquid, 0.5) : liquid);
            }
        }
        // A lit rim and a band of glaze.
        Px.bar(c, xs[5], ys[5], tilt, 0, w, -1, 0, 0xFFC08A60);
        Px.bar(c, x, y, tilt, -bw / 2, bw / 2, -2, 0, 0xFF5A3A26);
        return new double[] {xs[3], ys[3]};
    }

    /** The left and right edges of a polygon on row {@code y}, or null. */
    private static double[] span(double[] xs, double[] ys, double y) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
            if ((ys[i] > y) != (ys[j] > y)) {
                double x = xs[i] + (y - ys[i]) / (ys[j] - ys[i]) * (xs[j] - xs[i]);
                lo = Math.min(lo, x);
                hi = Math.max(hi, x);
            }
        }
        return lo < hi ? new double[] {lo, hi} : null;
    }

    /**
     * A metal bar or blade lying flat, from ({@code x0}) to ({@code x1}) on row {@code y}: {@code profile} gives its
     * half-height at each share 0 to 1 along it. Shaded as a rounded body, lit top, glowing by {@code heat}.
     */
    public static void stock(Canvas c, double x0, double x1, double y, java.util.function.DoubleUnaryOperator profile, double heat, int cold) {
        int base = heat > 0.05 ? Px.mix(cold, Liquid.molten(heat), Math.min(1, heat * 1.6)) : cold;
        int a = (int) Math.floor(x0), b = (int) Math.ceil(x1);
        for (int x = a; x < b; x++) {
            double t = (x + 0.5 - x0) / Math.max(1, x1 - x0);
            double hh = profile.applyAsDouble(t);
            if (hh <= 0.2) continue;
            int top = (int) Math.round(y - hh), bot = (int) Math.round(y + hh);
            if (bot <= top) bot = top + 1;
            c.fill(x, top - 1, x + 1, bot + 1, 0xFF100A08);
            c.fill(x, top, x + 1, bot, base);
            c.fill(x, top, x + 1, top + 1, Px.lighter(base, 0.45));
            if (bot - top > 2) c.fill(x, top + 1, x + 1, top + 2, Px.lighter(base, 0.2));
            c.fill(x, bot - 1, x + 1, bot, Px.darker(base, 0.35));
        }
        if (heat > 0.25) Px.glow(c, (x0 + x1) / 2, y, (x1 - x0) / 2 + 6, 10, Px.alpha(Liquid.molten(heat), 0.18 + heat * 0.25));
    }
}
