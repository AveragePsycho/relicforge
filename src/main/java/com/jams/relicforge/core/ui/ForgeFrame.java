package com.jams.relicforge.core.ui;

/**
 * The forge's window look (walnut, brass trim, parchment ink), the one relic panels use, drawn with
 * nothing but filled rectangles so screens, HUD plaques and offline previews all draw the same thing.
 */
public final class ForgeFrame {
    private ForgeFrame() {}

    public static final int WOOD_TOP = 0xF2241A12, WOOD_BOTTOM = 0xF2130E0A, EDGE = 0xFF0A0705, BRASS = 0xFFB08A48,
            BRASS_LIGHT = 0xFFE8C77A, BRASS_DARK = 0xFF5A4630, INK = 0xFFE9DFC8, MUTED = 0xFF8A8070, FIELD = 0xFF120D09,
            PLATE = 0xFF3A2C1F, PLATE_HOVER = 0xFF4A3828, GOOD = 0xFF7FD88A, VALUE = 0xFFFFD27A;

    /**
     * A framed walnut window: drop shadow, dark edge, wood shading top to bottom with faint grain (fixed by
     * {@code seed}), a brass inner outline with a lit top edge, and brass studs in the corners.
     */
    public static void window(StackCellArt.Filler g, int x, int y, int w, int h, long seed) {
        g.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x70000000);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, EDGE);
        body(g, x, y, w, h, seed);
    }

    /**
     * {@link #window}'s face alone, drawn inside the box with no edge or shadow outside it: for a panel another screen
     * places (a recipe viewer's category), where nothing may spill over its neighbours.
     */
    public static void inset(StackCellArt.Filler g, int x, int y, int w, int h, long seed) {
        g.fill(x, y, x + w, y + h, EDGE);
        body(g, x + 1, y + 1, w - 2, h - 2, seed);
    }

    private static void body(StackCellArt.Filler g, int x, int y, int w, int h, long seed) {
        int r = x + w, b = y + h;
        wood(g, x, y, w, h);
        for (int i = 0; i < Math.max(2, h / 16); i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int gy = y + 4 + (int) ((seed >>> 33) % Math.max(1, h - 8));
            int gx = x + 3 + (int) ((seed >>> 13) % Math.max(1, w / 2));
            int len = Math.min(r - 3 - gx, 30 + (int) ((seed >>> 50) % Math.max(1, w / 3)));
            if (len > 0) g.fill(gx, gy, gx + len, gy + 1, 0x0CFFFFFF);
        }
        outline(g, x + 2, y + 2, w - 4, h - 4, BRASS);
        g.fill(x + 3, y + 3, r - 3, y + 4, 0x40FFFFFF);
        for (int[] c : new int[][] {{x + 4, y + 4}, {r - 6, y + 4}, {x + 4, b - 6}, {r - 6, b - 6}}) {
            g.fill(c[0], c[1], c[0] + 2, c[1] + 2, BRASS_LIGHT);
            g.fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, BRASS_DARK);
        }
    }

    /** A small plaque (HUD labels, the radial menu's readout): edge, wood, brass outline, an accent line on top. */
    public static void plaque(StackCellArt.Filler g, int x, int y, int w, int h, int accent) {
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x60000000);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, EDGE);
        wood(g, x, y, w, h);
        outline(g, x + 1, y + 1, w - 2, h - 2, BRASS_DARK);
        g.fill(x + 2, y + 1, x + w - 2, y + 2, 0xFF000000 | accent);
    }

    /** Wood shading in four bands, top lighter than the bottom. */
    static void wood(StackCellArt.Filler g, int x, int y, int w, int h) {
        for (int i = 0; i < 4; i++) {
            int y0 = y + h * i / 4, y1 = y + h * (i + 1) / 4;
            g.fill(x, y0, x + w, y1, mix(WOOD_TOP, WOOD_BOTTOM, i / 3.0));
        }
    }

    /** A heading's rule: a brass line with a faint highlight under it, from x0 to x1. */
    public static void rule(StackCellArt.Filler g, int x0, int x1, int y) {
        if (x1 <= x0) return;
        g.fill(x0, y, x1, y + 1, BRASS_DARK);
        g.fill(x0, y + 1, x1, y + 2, 0x14FFFFFF);
    }

    /** A 1px outline, inside the box. */
    public static void outline(StackCellArt.Filler g, int x, int y, int w, int h, int argb) {
        g.fill(x, y, x + w, y + 1, argb);
        g.fill(x, y + h - 1, x + w, y + h, argb);
        g.fill(x, y + 1, x + 1, y + h - 1, argb);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    /** A brass-framed bar: dark field, a two-tone fill to {@code share}, a lit top edge. */
    public static void bar(StackCellArt.Filler g, int x, int y, int w, int h, double share, int top, int bottom) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BRASS_DARK);
        g.fill(x, y, x + w, y + h, FIELD);
        int f = (int) Math.round(w * Math.max(0, Math.min(1, share)));
        if (f <= 0) return;
        g.fill(x, y, x + f, y + h, bottom);
        g.fill(x, y, x + f, y + Math.max(1, h / 2), top);
        g.fill(x, y, x + f, y + 1, 0x50FFFFFF);
        if (f < w) g.fill(x + f - 1, y, x + f, y + h, 0xC0FFFFFF);
    }

    /** Blends two ARGB colours, alpha included. */
    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 0; s <= 24; s += 8) {
            int ca = a >>> s & 255, cb = b >>> s & 255;
            out |= (int) Math.round(ca + (cb - ca) * t) << s;
        }
        return out;
    }
}
