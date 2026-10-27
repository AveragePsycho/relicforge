package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Interstice's look for its pages (guide pass 2026-10-27, Q5 A), the StitchDemo's colours: straw-gold Strand fibre
 * with pale bindings over the dark, and the Annex's ribbed plating with its lit knots.
 */
final class StrandArt {
    private StrandArt() {}

    static final int VOID = 0xFF0C0A12, WEB = 0xFF3C4654, FIBRE = 0xFFC9B45A, FIBRE_DARK = 0xFF8C7C3A, BIND = 0xFFEDEBDD,
            PLATE = 0xFF1E1A2A, PLATE_RIB = 0xFF3A3150, KNOT = 0xFF4FE0C8;

    static void backdrop(Canvas c, int x, int y, int w, int h) {
        c.fill(x, y, x + w, y + h, VOID);
        for (int i = 0; i < 3; i++) c.fill(x, y + 14 + i * 20, x + w, y + 16 + i * 20, Draw.alpha(WEB, 0.3));
    }

    /** A Strand from x0 to x1 with its top at y, {@code th} thick: fibre with a stepped twist, a binding every few steps. */
    static void strand(Canvas c, int x0, int x1, int y, int th) {
        for (int sx = x0; sx < x1; sx += 6) {
            int k = (sx - x0) / 6;
            boolean bind = k % 7 == 0;
            c.fill(sx, bind ? y - 2 : y, Math.min(sx + 6, x1), bind ? y + th + 2 : y + th, bind ? BIND : (k & 1) == 0 ? FIBRE : FIBRE_DARK);
            if (!bind) c.fill(sx + (k % 3) * 2, y + 3, sx + (k % 3) * 2 + 2, y + th - 3, FIBRE_DARK);
        }
    }

    /** Plating over a Strand from x0 to x1: ribbed dark plate, one block proud, with knots lit on its top. */
    static void plating(Canvas c, int x0, int x1, int y, int th, float t, int... knots) {
        c.fill(x0, y - 2, x1, y + th + 2, PLATE);
        for (int rx = x0 + 2; rx < x1; rx += 5) c.fill(rx, y - 2, rx + 1, y + th + 2, PLATE_RIB);
        for (int k : knots) {
            if (k < x0 || k > x1) continue;
            c.fill(k - 2, y - 6, k + 3, y - 2, PLATE_RIB);
            Draw.disc(c, k + 0.5, y - 7, 2, Draw.alpha(KNOT, 0.7 + 0.3 * Math.sin(t * 0.2 + k)));
        }
    }
}
