package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Blight's look for the endgame pages (rf314): dark chitin with a purple sheen and a teal lattice glow, the
 * colours of the Works blocks and their renderers. Shared shapes: a Heart, veins, a cocoon, a blighted creature.
 */
final class BlightArt {
    private BlightArt() {}

    static final int CHITIN = 0xFF181020, SHEEN = 0xFF6E5A94, TEAL = 0xFF4FE0C8, ICHOR = 0xFF3FD0FF, RESIN = 0xFFE0A040,
            GROUND = 0xFF2A2018, SOIL = 0xFF3A2C1F;

    /** A dim Blight-sky backdrop, purple at the top fading toward a teal haze near {@code y + h}. */
    static void backdrop(Canvas c, int x, int y, int w, int h) {
        for (int i = 0; i < 6; i++) {
            int y0 = y + h * i / 6, y1 = y + h * (i + 1) / 6;
            c.fill(x, y0, x + w, y1, Draw.lerp(0xFF3A2E52, 0xFF2A4C52, i / 5.0));
        }
    }

    /** A ground strip from x0 to x1 with its top at y. */
    static void ground(Canvas c, int x0, int x1, int y, int bottom) {
        c.fill(x0, y, x1, y + 2, SOIL);
        c.fill(x0, y + 2, x1, bottom, GROUND);
    }

    /** A Hive Heart: a chitin mound with a beating teal core, centred on (cx, top of ground y). */
    static void heart(Canvas c, int cx, int y, float t) {
        double beat = 0.5 + 0.5 * Math.sin(t * 0.25);
        c.fill(cx - 10, y - 4, cx + 10, y, CHITIN);
        c.fill(cx - 7, y - 9, cx + 7, y - 4, CHITIN);
        c.fill(cx - 4, y - 12, cx + 4, y - 9, CHITIN);
        c.fill(cx - 7, y - 9, cx + 7, y - 8, SHEEN);
        Draw.disc(c, cx, y - 6, 3 + beat, Draw.alpha(TEAL, 0.5 + 0.5 * beat));
        Draw.disc(c, cx, y - 6, 1.5, Draw.WHITE);
    }

    /** A vein along the ground from x0 to x1 (either way), with a pulse running out from the Heart. */
    static void vein(Canvas c, int x0, int x1, int y, float t) {
        int lo = Math.min(x0, x1), hi = Math.max(x0, x1);
        c.fill(lo, y, hi, y + 1, Draw.alpha(TEAL, 0.55));
        for (int x = lo; x < hi; x += 7) c.fill(x, y + 1, x + 2, y + 3, Draw.alpha(SHEEN, 0.9));
        int len = hi - lo;
        if (len < 6) return;
        int p = (int) (t * 1.5f) % len;
        int px = x1 >= x0 ? x0 + p : x0 - p;
        c.fill(px - 1, y - 1, px + 2, y + 1, TEAL);
    }

    /** A cocoon on the ground at (cx, y), swelling as {@code hatch} goes 0..1. */
    static void cocoon(Canvas c, int cx, int y, double hatch) {
        int r = 3 + (int) Math.round(hatch * 2);
        c.fill(cx - r, y - 2 * r - 2, cx + r, y, CHITIN);
        c.fill(cx - r + 1, y - 2 * r - 1, cx + r - 1, y - 2 * r, SHEEN);
        c.fill(cx - 1, y - r - 2, cx + 1, y - r, Draw.alpha(TEAL, 0.3 + 0.7 * hatch));
    }

    /**
     * A four-legged creature standing at (x, ground), 22 px long; {@code blight} 0..1 turns its hide to chitin and
     * grows teal crystals on its back.
     */
    static void creature(Canvas c, int x, int ground, double blight, int dir, float t) {
        int hide = Draw.lerp(0xFFB08060, CHITIN, blight), belly = Draw.lerp(0xFFD8B090, SHEEN, blight);
        int step = (int) (t / 4) % 2;
        c.fill(x - 9, ground - 12, x + 9, ground - 5, hide);
        c.fill(x - 9, ground - 6, x + 9, ground - 5, belly);
        int hx = dir > 0 ? x + 9 : x - 15;
        c.fill(hx, ground - 14, hx + 6, ground - 8, hide);
        c.fill(dir > 0 ? hx + 4 : hx, ground - 12, dir > 0 ? hx + 6 : hx + 2, ground - 11, blight > 0.5 ? TEAL : 0xFF201010);
        for (int i = 0; i < 4; i++) {
            int lx = x - 8 + i * 5, lift = (i + step) % 2;
            c.fill(lx, ground - 5, lx + 2, ground - lift, hide);
        }
        if (blight > 0.3) {
            int n = (int) Math.round((blight - 0.3) / 0.7 * 3);
            for (int i = 0; i < n; i++) {
                int sx = x - 5 + i * 5, hgt = 3 + i % 2 * 2;
                c.fill(sx, ground - 12 - hgt, sx + 2, ground - 12, TEAL);
                c.fill(sx, ground - 12 - hgt, sx + 1, ground - 11 - hgt, Draw.WHITE);
            }
        }
    }

    /** A small label chip with a tooltip over it. */
    static void tag(Canvas c, String key, int cx, int y, int colour, String tip) {
        int w = c.width(key);
        c.fill(cx - w / 2 - 3, y - 2, cx + w / 2 + 4, y + 10, 0xC0000000);
        c.fill(cx - w / 2 - 3, y + 10, cx + w / 2 + 4, y + 11, Draw.alpha(colour, 0.7));
        c.text(key, cx - w / 2, y, colour);
        if (tip != null) c.tip(cx - w / 2 - 3, y - 2, w + 7, 13, tip);
    }
}
