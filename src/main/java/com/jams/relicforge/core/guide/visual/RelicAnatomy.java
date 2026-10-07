package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * How to read a relic: a relic's tooltip, line by line. One line at a time lights up (or the one under the
 * mouse) and the panel beside it says what that part decides. Lines are {@code guide.relicforge.ui.anatomy.<part>},
 * what they mean {@code .<part>.what}.
 */
public final class RelicAnatomy extends Anim {
    static final String[] PARTS = {"name", "rank", "use", "delivery", "elements", "payload", "motif", "modifier", "signature"};
    private static final int[] COLOURS = {Draw.rank(2), 0xFFAAAAAA, 0xFFAAAAAA, 0xFFAAAAAA, 0xFFAAAAAA, 0xFFAAAAAA, 0xFFAAAAAA,
            0xFFAAAAAA, 0xFFFFAA00};
    private static final int EACH = 55, ROW = 12;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int tipX = x + 4, tipY = y + 4, tipW = 124, tipH = PARTS.length * ROW + 6;
        int lit = (int) (t / EACH) % PARTS.length;
        for (int i = 0; i < PARTS.length; i++) if (c.hovering(tipX, tipY + 3 + i * ROW, tipW, ROW)) lit = i;
        // The tooltip, as the game draws one.
        c.fill(tipX - 1, tipY, tipX + tipW + 1, tipY + tipH, 0xF0100010);
        c.fill(tipX, tipY - 1, tipX + tipW, tipY + tipH + 1, 0xF0100010);
        Draw.outline(c, tipX, tipY, tipW, tipH, 0x505000FF);
        for (int i = 0; i < PARTS.length; i++) {
            int ry = tipY + 3 + i * ROW;
            if (i == lit) c.fill(tipX + 1, ry - 1, tipX + tipW - 1, ry + ROW - 2, 0x40F2C14E);
            String key = "guide.relicforge.ui.anatomy." + PARTS[i];
            int col = i == lit ? (i == 0 || i == 8 ? COLOURS[i] : Draw.WHITE) : COLOURS[i];
            if (i == 0) c.icon(com.jams.relicforge.core.guide.Icon.relic("rare"), tipX + 2, ry - 3, 0.75f);
            int lx = tipX + (i == 0 ? 17 : 4);
            float fit = Math.min(1, (tipX + tipW - 3 - lx) / (float) Math.max(1, c.width(key)));
            if (fit < 1) c.scaled(key, lx, ry + 1, fit, col);
            else c.text(key, lx, ry, col);
        }
        // What the lit line decides.
        int px = tipX + tipW + 8, pw = x + w - 4 - px;
        int ly = tipY + 3 + lit * ROW + 4;
        c.fill(tipX + tipW + 1, ly, px - 2, ly + 1, Draw.EMBER);
        c.fill(px - 2, Math.min(ly, y + 8), px - 1, Math.max(ly + 1, y + 9), Draw.EMBER);
        String part = "guide.relicforge.ui.anatomy." + PARTS[lit];
        c.text(part + ".label", px + 2, y + 6, Draw.EMBER);
        float fade = Math.min(1, (t % EACH) / 8f);
        c.paragraph(part + ".what", px + 2, y + 20, pw - 2, Draw.alpha(Draw.TEXT, c.hovering(tipX, tipY, tipW, tipH) ? 1 : Math.max(0.15f, fade)));
    }
}
