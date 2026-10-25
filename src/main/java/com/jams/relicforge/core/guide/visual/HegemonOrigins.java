package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The two ways a Hegemon comes (rf320; audit P12 for the calm pace). Left, Ascension: a Heart Seed falls into a Throne
 * and it swallows its Sovereign; a Crucible opens below it. Right, Convergence: Hives near one another join with
 * filaments across the sky for a day once their Summons is struck, then a Spire bursts up and the Crucible waits beneath.
 */
public final class HegemonOrigins extends Anim {
    private static final int PERIOD = 220;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        float t = time(partial), p = (t % PERIOD) / PERIOD;
        int half = w / 2;
        c.fill(x + half, y + 4, x + half + 1, y + h - 4, Draw.FRAME);
        Draw.centred(c, "guide.relicforge.ui.hegemon.ascension", x + half / 2, y + 4, Draw.EMBER);
        Draw.centred(c, "guide.relicforge.ui.hegemon.convergence", x + half + half / 2, y + 4, Draw.EMBER);
        c.tip(x, y, half, 14, "guide.relicforge.ui.hegemon.ascension.tip");
        c.tip(x + half, y, half, 14, "guide.relicforge.ui.hegemon.convergence.tip");

        // Ascension: a Heart Seed falls down the shaft into the Throne; the Throne sinks into a Crucible.
        int lx = x + half / 2, ground = y + 34;
        BlightArt.ground(c, x + 6, x + half - 6, ground, ground + 3);
        BlightArt.heart(c, lx, ground, t);
        int throneY = ground + 30;
        if (p < 0.5f) {
            int sy = ground + 6 + (int) ((throneY - ground - 8) * Math.min(1, p / 0.45f));
            Draw.disc(c, lx + 12, sy, 2, BlightArt.ICHOR);
            c.tip(lx + 8, sy - 4, 8, 8, "guide.relicforge.ui.hegemon.heart_seed.tip");
        }
        c.fill(lx - 34, throneY, lx + 34, throneY + 14, BlightArt.CHITIN);
        Draw.outline(c, lx - 34, throneY, 68, 14, BlightArt.SHEEN);
        c.text("guide.relicforge.ui.hold.throne", lx - c.width("guide.relicforge.ui.hold.throne") / 2, throneY + 3, Draw.MUTED);
        if (p > 0.5f) {
            float open = Math.min(1, (p - 0.5f) / 0.25f);
            int cy = throneY + 30;
            Draw.arrowDown(c, lx, throneY + 15, 9, BlightArt.TEAL);
            crucible(c, lx, cy, open, t);
        }

        // Convergence: three Hives, filaments arcing between them, then a Spire.
        int rx = x + half + 6, rw = half - 12, rg = y + h - 30;
        BlightArt.ground(c, rx, rx + rw, rg, rg + 3);
        int[] hx = {rx + 14, rx + rw / 2, rx + rw - 14};
        for (int i = 0; i < 3; i++) BlightArt.heart(c, hx[i], rg, t + i * 9);
        // The Summons the Crew struck: a core in a cage, its light running up.
        int sux = rx + rw - 4;
        c.fill(sux - 2, rg - 6, sux + 2, rg, BlightArt.CHITIN);
        c.fill(sux - 1, rg - 5, sux + 1, rg - 1, p < 0.1f ? Draw.WHITE : BlightArt.TEAL);
        if (p < 0.1f) c.fill(sux, rg - 18, sux + 1, rg - 6, Draw.alpha(BlightArt.TEAL, 0.6));
        c.tip(sux - 3, rg - 8, 7, 8, "guide.relicforge.ui.hegemon.summons.tip");
        float link = Math.min(1, p / 0.4f);
        for (int i = 0; i < 2; i++) arc(c, hx[i], hx[i + 1], rg - 12, link, t);
        arc(c, hx[0], hx[2], rg - 12, link, t);
        if (p > 0.45f) {
            float rise = Math.min(1, (p - 0.45f) / 0.3f);
            int sh = (int) (rise * 56), sx = (hx[0] + hx[1]) / 2;
            for (int i = 0; i < sh; i++) {
                int hw = Math.max(1, 5 - i / 12);
                c.fill(sx - hw, rg - i, sx + hw, rg - i + 1, i % 8 == 0 ? BlightArt.SHEEN : BlightArt.CHITIN);
            }
            if (rise >= 1) {
                c.fill(sx - 1, rg - sh - 4, sx + 1, rg - sh, Draw.WHITE);
                crucible(c, sx, rg + 12, 1, t);
            }
            c.tip(sx - 6, rg - sh, 12, sh, "guide.relicforge.ui.hegemon.spire");
        }
    }

    /** A filament arcing over the sky from a to b, drawn {@code share} of the way. */
    private static void arc(Canvas c, int a, int b, int base, float share, float t) {
        int n = (int) (Math.abs(b - a) / 2 * share);
        int height = 10 + Math.abs(b - a) / 4;
        for (int i = 0; i < n; i++) {
            double f = i / (double) (Math.abs(b - a) / 2);
            int px = (int) (a + (b - a) * f), py = (int) (base - Math.sin(f * Math.PI) * height);
            boolean pulse = ((int) (t * 0.8f) - i) % 12 == 0;
            c.fill(px, py, px + 2, py + 1, pulse ? Draw.WHITE : Draw.alpha(BlightArt.TEAL, 0.7));
        }
    }

    /** A Crucible's lit cell, a hexagon of teal glass, opening as {@code open} goes 0..1. */
    private static void crucible(Canvas c, int cx, int cy, float open, float t) {
        int r = (int) (4 + open * 7);
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy) / 2;
            c.fill(cx - half, cy + dy, cx + half, cy + dy + 1, Draw.alpha(BlightArt.CHITIN, 0.95));
        }
        Draw.ring(c, cx, cy, r, Draw.alpha(BlightArt.TEAL, 0.5 + 0.3 * Math.sin(t * 0.2)), 1);
        Draw.disc(c, cx, cy, 2 + open, BlightArt.ICHOR);
    }
}
