package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.blight.ledger.Renown;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Renown with the Ledger (rf295): the seven ranks as a table read straight from {@link Renown} (renown needed, the
 * strongest target you may take, contracts held at once), with a marker climbing it. From Noted the Bargainer
 * starts to find you.
 */
public final class RenownLadder extends Anim {
    private static final int EACH = 40;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int n = Renown.RANKS.length, lit = (int) (t / EACH) % n;
        int row = 14, top = y + 18;
        int[] col = {x + 20, x + 96, x + 148, x + 200};
        c.text("guide.relicforge.ui.renown.rank", col[0], y + 4, Draw.EMBER);
        c.text("guide.relicforge.ui.renown.needed", col[1], y + 4, Draw.EMBER);
        c.text("guide.relicforge.ui.renown.strain", col[2], y + 4, Draw.EMBER);
        c.text("guide.relicforge.ui.renown.held", col[3], y + 4, Draw.EMBER);
        c.tip(col[2], y + 2, 50, 12, "guide.relicforge.ui.renown.strain.tip");
        c.tip(col[3], y + 2, 44, 12, "guide.relicforge.ui.renown.held.tip");
        for (int r = 0; r < n; r++) if (c.hovering(x + 2, top + r * row - 2, w - 4, row)) lit = r;
        for (int r = 0; r < n; r++) {
            int ry = top + r * row;
            boolean on = r == lit, reached = r <= lit;
            if (on) c.fill(x + 2, ry - 2, x + w - 2, ry + row - 2, Draw.alpha(Draw.EMBER, 0.18));
            // The rail and its rung.
            c.fill(x + 8, ry - 2, x + 10, ry + row - 2, reached ? Draw.EMBER : Draw.FRAME);
            c.fill(x + 5, ry + 3, x + 13, ry + 5, reached ? Draw.WARN : Draw.FRAME);
            int colour = on ? Draw.WHITE : reached ? Draw.TEXT : Draw.MUTED;
            c.text("ledger.relicforge.rank." + Renown.RANKS[r], col[0], ry, colour);
            c.text("=" + Renown.AT[r], col[1], ry, colour);
            int max = Renown.maxStrain(r);
            if (max == Integer.MAX_VALUE) c.text("guide.relicforge.ui.renown.any", col[2], ry, colour);
            else c.text("=" + max, col[2], ry, colour);
            c.text("=" + Renown.slots(r), col[3], ry, colour);
            if (r == 1) c.tip(x + 2, ry - 2, w - 4, row, "guide.relicforge.ui.renown.bargainer");
        }
    }
}
