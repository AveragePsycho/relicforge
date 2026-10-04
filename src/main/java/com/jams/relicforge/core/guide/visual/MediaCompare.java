package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.Medium;

/** Water, oil and essence side by side, with how fast, how forgiving and how potent each is (from {@link Medium}). */
public final class MediaCompare extends Anim {
    private static final int[] LIQUID = {0xFF2A5AA0, 0xFF5A4818, 0xFF6A3AA0};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cw = w / 3;
        int lit = (int) (t / 60) % 3;
        for (int i = 0; i < 3; i++) {
            Medium m = Medium.values()[i];
            int cx = x + i * cw + 6, cww = cw - 12;
            boolean on = i == lit;
            Draw.centred(c, "workshop.relicforge.medium." + m.id(), cx + cww / 2, y + 4, on ? Draw.EMBER : Draw.TEXT);
            int tx = cx + 6, ty = y + 18, tw = cww - 12;
            c.fill(tx, ty, tx + tw, ty + 22, 0xFF6B4A2B);
            c.fill(tx + 3, ty + 3, tx + tw - 3, ty + 19, LIQUID[i]);
            int sheen = (int) ((t * 1.2f + i * 20) % (tw + 20)) - 10;
            if (sheen > 3 && sheen < tw - 12) c.fill(tx + sheen, ty + 4, tx + sheen + 8, ty + 5, 0x60FFFFFF);
            row(c, "guide.relicforge.ui.speed", m.rate / 1.2, cx, y + 48, cww, Draw.ICE);
            row(c, "guide.relicforge.ui.forgiving", (m.tolerance - 0.1) / 0.07 * (m == Medium.OIL ? 1.6 : 1), cx, y + 70, cww, Draw.GOOD);
            row(c, "guide.relicforge.ui.potency", (m.potency - 0.94) / 0.11, cx, y + 92, cww, Draw.EMBER);
            if (on) Draw.outline(c, cx - 2, y + 1, cww + 4, h - 2, Draw.alpha(Draw.EMBER, 0.6));
        }
    }

    private static void row(Canvas c, String key, double v, int x, int y, int w, int col) {
        c.text(key, x, y, Draw.MUTED);
        Draw.bar(c, x, y + 11, w, 4, v, col);
    }
}
