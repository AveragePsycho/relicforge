package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * rf758 (expandable stations): a station core grows its body sideways, parts drop onto the body, and the footing's
 * grade sets how many part slots light up.
 */
public final class BuildOutDemo extends Anim {
    private static final int BLOCK = 16;
    /** Part spots, nearest first: on the core, on the bed, then against the bed's ends. */
    private static final int[] SPOTS = {0, -1, 1, -2, 2, 3};
    private static final int[] PART_COLOURS = {0xFFB0B4BC, 0xFF6A4A2E, 0xFFE89A3C, 0xFF5A8AC8};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % 240;
        int grade = (int) (time(partial) / 240) % 3;
        int body = Math.min(4, (int) (t / 20));            // bed blocks laid out, two each side
        int parts = t < 100 ? 0 : Math.min(2 + grade * 2, (int) ((t - 100) / 22) + 1);
        int cx = x + w / 2, ground = y + 70;
        // Footing row, coloured by grade.
        for (int i = -3; i <= 3; i++)
            Draw.box(c, cx - BLOCK / 2 + i * BLOCK, ground, BLOCK, BLOCK / 2, Draw.tier(grade), Draw.EDGE);
        // Core in the middle, then bed blocks either side.
        Draw.box(c, cx - BLOCK / 2, ground - BLOCK, BLOCK, BLOCK, Draw.BRASS_LIGHT, Draw.EDGE);
        for (int i = 0; i < body; i++) {
            int side = i % 2 == 0 ? 1 : -1, step = i / 2 + 1;
            Draw.box(c, cx - BLOCK / 2 + side * step * BLOCK, ground - BLOCK, BLOCK, BLOCK, 0xFF5A5048, Draw.EDGE);
        }
        // Parts drop onto the body, nearest first.
        for (int i = 0; i < parts; i++) {
            int px = cx - BLOCK / 2 + SPOTS[i] * BLOCK;
            int top = Math.abs(SPOTS[i]) > 2 ? ground - BLOCK : ground - 2 * BLOCK;
            float drop = Math.max(0, 1 - ((t - 100) - i * 22) / 10f);
            int py = top - (int) (drop * 20);
            Draw.box(c, px + 3, py + 4, BLOCK - 6, BLOCK - 4, PART_COLOURS[i % PART_COLOURS.length], Draw.EDGE);
        }
        // Part slots set by the footing grade.
        int slots = 2 + grade * 2;
        for (int i = 0; i < 6; i++) {
            int sx = cx - 6 * 7 + i * 14 + 1;
            int colour = i >= slots ? Draw.TRACK : i < parts ? Draw.GOOD : Draw.INSET;
            c.fill(sx, y + 96, sx + 10, y + 102, colour);
        }
        Draw.centred(c, "guide.relicforge.ui.build.grade." + Draw.TIERS[grade], cx, y + 108, Draw.MUTED);
    }
}
