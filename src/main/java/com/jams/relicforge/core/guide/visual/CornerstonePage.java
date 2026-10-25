package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * One cornerstone's page (rf558): the rite's token and name on the left, and on the right the three ways in, drawn as
 * the keys the reader has bound (cast, sneak + cast, the relic's panel), lit one after another; under them what it
 * becomes at Mythic. The caption says what each press does. Passive cornerstones (nothing cast) show only the panel key.
 */
public final class CornerstonePage extends Anim {
    private static final int MYTHIC = Draw.rank(4);
    private final String rite;
    private final Icon icon;
    private final boolean cast;

    /** {@code cast}: whether the rite is pressed at all (the Phoenix and Ravenous Edge work on their own). */
    public CornerstonePage(String rite, Icon icon, boolean cast) {
        this.rite = rite;
        this.icon = icon;
        this.cast = cast;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        String ui = "guide.relicforge.ui.cornerstone.";
        // The token: the rite's icon in a socket, its name under it.
        int lw = 84, sx = x + lw / 2 - 20, sy = y + 10;
        Draw.socket(c, sx, sy, 40, Draw.alpha(MYTHIC, 0.35 + 0.15 * Math.sin(t * 0.08)));
        c.icon(icon, sx + 4, sy + 4, 2f);
        Draw.centred(c, ui + rite, x + lw / 2, sy + 46, Draw.BRASS_LIGHT);
        c.tip(x + 4, sy, lw - 8, 56, ui + "tip");

        // The ways in, as bound: each lights in turn.
        int rx = x + lw + 10, ry = y + 10;
        int lit = (int) (t / 30) % (cast ? 3 : 1);
        if (cast) {
            row(c, rx, ry, lit == 0, new String[]{"guide.relicforge.ui.key.cast"}, ui + "cast");
            row(c, rx, ry + 20, lit == 1, new String[]{"guide.relicforge.ui.key.sneak", "guide.relicforge.ui.key.cast"}, ui + "sneak_cast");
            row(c, rx, ry + 40, lit == 2, new String[]{"guide.relicforge.ui.key.panel"}, ui + "panel");
        } else {
            row(c, rx, ry + 20, true, new String[]{"guide.relicforge.ui.key.panel"}, ui + "panel");
        }

        // What it becomes at Mythic.
        int my = y + h - 34;
        c.fill(x + 6, my - 5, x + w - 6, my - 4, Draw.FRAME);
        String chip = ui + "mythic";
        int cw = c.width(chip);
        c.fill(x + 8, my - 1, x + 16 + cw, my + 10, Draw.alpha(MYTHIC, 0.22));
        c.fill(x + 8, my + 10, x + 16 + cw, my + 11, MYTHIC);
        c.text(chip, x + 12, my + 1, MYTHIC);
        c.paragraph(ui + rite + ".mythic", x + 22 + cw, my + 1, w - 30 - cw, Draw.TEXT);
    }

    /** A row of key caps (joined by "+"), lit when {@code down}, and what the press is called. */
    private static void row(Canvas c, int x, int y, boolean down, String[] keys, String label) {
        int kx = x;
        for (int i = 0; i < keys.length; i++) {
            if (i > 0) {
                Draw.plus(c, kx + 4, y + 7, Draw.MUTED);
                kx += 10;
            }
            kx += Draw.key(c, keys[i], kx, y, down) + 2;
        }
        c.text(label, Math.max(kx + 6, x + 70), y + 3, down ? Draw.TEXT : Draw.MUTED);
    }
}
