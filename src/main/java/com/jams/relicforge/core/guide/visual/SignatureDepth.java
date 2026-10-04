package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * How deep a signature goes by rank: a tower of parts per rank, each rank adding a block (a consume
 * rule, the other scalings, a second effect, a twist), built up one rank at a time.
 */
public final class SignatureDepth extends Anim {
    /** The parts each rank has, bottom up, as lang keys under guide.relicforge.sig.part. */
    private static final String[][] TOWERS = {
            {"effect"},
            {"effect", "consume"},
            {"effect", "consume", "scaling"},
            {"effect", "consume", "scaling", "effect2"},
            {"effect", "consume", "scaling", "effect2", "twist"}};
    private static final int[] COLOURS = {0xFF6BE08A, 0xFFE0524D, 0xFF5FD4E0, 0xFF9BE33A, 0xFFF2C14E};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int shown = Math.min(5, (int) (t / 20) % 8);
        int cw = w / 5, base = y + h - 18;
        for (int i = 0; i < 5; i++) {
            int cx = x + i * cw + cw / 2;
            Draw.rankChip(c, i, cx, base + 4);
            if (i >= shown) continue;
            for (int k = 0; k < TOWERS[i].length; k++) {
                int by = base - 14 - k * 16;
                boolean fresh = k == TOWERS[i].length - 1 && i == shown - 1;
                int col = COLOURS[k];
                c.fill(cx - 16, by, cx + 16, by + 13, Draw.alpha(col, fresh ? 0.95 : 0.6));
                c.fill(cx - 16, by, cx + 16, by + 1, Draw.lerp(col, Draw.WHITE, 0.5));
            }
        }
        // The legend, in two rows along the top.
        int lx = x + 4, ly = y + 3;
        for (int k = 0; k < 5; k++) {
            if (k == 3) {
                lx = x + 4;
                ly += 11;
            }
            c.fill(lx, ly + 1, lx + 7, ly + 8, COLOURS[k]);
            lx += 10 + c.text("guide.relicforge.sig.part." + TOWERS[4][k], lx + 10, ly, Draw.TEXT) + 10;
        }
    }
}
