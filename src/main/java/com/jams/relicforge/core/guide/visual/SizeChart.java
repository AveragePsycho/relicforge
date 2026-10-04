package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Sunken Facsimiles to scale against a smith and a boat, on a grid of blocks: a common one several
 * blocks long, a great one bigger than the boat, and the Megalodon, over ten (drawn at 4, 7 and 12).
 */
public final class SizeChart extends Anim {
    private static final int BLOCK = 10, LEFT = 70;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int left = x + LEFT;
        // Water, and a block grid.
        c.fill(left - 4, y + 2, x + w - 2, y + h - 2, 0xFF14243A);
        for (int gx = left; gx < x + w - 2; gx += BLOCK) c.fill(gx, y + 2, gx + 1, y + h - 2, 0x18FFFFFF);
        // A smith (two blocks) and a boat for scale.
        Draw.player(c, left + 6, y + 24, 2 * BLOCK);
        c.fill(left + 16, y + 18, left + 30, y + 22, 0xFF8A6238);
        c.fill(left + 17, y + 22, left + 29, y + 24, 0xFF6B4A2B);
        c.text("guide.relicforge.ui.boat", x + 4, y + 12, Draw.MUTED);
        row(c, t, x, left, y + 40, 4, 0xFF6A7A88, "guide.relicforge.ui.size.common", 1);
        row(c, t, x, left, y + 64, 7, 0xFF56606E, "guide.relicforge.ui.size.great", 2);
        row(c, t, x, left, y + 92, 12, 0xFF3E4652, "guide.relicforge.ui.size.megalodon", 3);
    }

    private static void row(Canvas c, float t, int x, int left, int cy, int blocks, int colour, String label, int seed) {
        int len = blocks * BLOCK, dy = (int) Math.round(Math.sin(t * 0.08 + seed) * 2);
        int drift = (int) Math.round(Math.sin(t * 0.03 + seed * 2) * 3);
        Silhouette.fish(c, left + len / 2 + 2 + drift + 3, cy + dy, len, colour, t, seed);
        c.text(label, x + 4, cy - 4, Draw.TEXT);
        c.text("guide.relicforge.ui.blocks", x + 4, cy + 6, Draw.MUTED, blocks + (blocks >= 12 ? "+" : ""));
    }
}
