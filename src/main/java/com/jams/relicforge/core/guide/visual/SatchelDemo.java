package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Research Satchels (rf481 reveal, rf558 page): hold use and the seal breaks, then the cards are dealt face down and
 * turn over one by one, the best last and largest. Below, the Slip that came with it is filed at a Ledger Board for Renown.
 */
public final class SatchelDemo extends Anim {
    private static final int ROUND = 220;
    /** The cards of one satchel, worst first, as the reveal deals them. */
    private static final int[] DEAL = {0, 0, 1, 3};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float k = cycle(partial, ROUND), t = time(partial);
        int sx = x + 14, sy = y + 22;
        // The satchel, and the hold that breaks its seal.
        c.icon(Icon.of("research_satchel"), sx, sy, 2f);
        double hold = Math.min(1, k / 0.22);
        boolean open = k >= 0.22f;
        if (!open) {
            Draw.mouse(c, sx + 36, sy + 2, ((int) t / 4) % 2 == 0);
            Draw.bar(c, sx, sy + 36, 32, 3, hold, Draw.BRASS_LIGHT);
            Draw.centred(c, "guide.relicforge.ui.satchel.hold", sx + 16, sy - 12, Draw.MUTED);
        } else if (k < 0.3f) {
            double f = (k - 0.22) / 0.08;
            for (int j = 0; j < 6; j++) {
                double a = j * Math.PI / 3;
                int px = (int) (sx + 16 + Math.cos(a) * (6 + f * 12)), py = (int) (sy + 16 + Math.sin(a) * (6 + f * 12));
                c.fill(px, py, px + 2, py + 2, Draw.alpha(0xFFB02020, 1 - f));
            }
        }

        // The cards: dealt face down, then turned over in order, each a little bigger than the last.
        int cardsX = x + 74;
        for (int i = 0; i < DEAL.length; i++) {
            float dealt = 0.26f + i * 0.04f, turned = 0.44f + i * 0.09f;
            if (k < dealt) continue;
            int cw = 26 + i * 3, ch = 36 + i * 4;
            int cx = cardsX + i * 40, cy = y + 16 + (40 - ch) / 2;
            boolean faceUp = k >= turned;
            // Turning over: the card narrows, then opens on its face.
            double flip = faceUp ? Math.min(1, (k - turned) / 0.03) : 1;
            int half = (int) Math.max(1, cw / 2.0 * flip);
            int mid = cx + cw / 2;
            if (!faceUp) {
                Draw.box(c, mid - half, cy, half * 2, ch, Draw.CARD, Draw.BRASS);
                c.fill(mid - 3, cy + ch / 2 - 3, mid + 3, cy + ch / 2 + 3, Draw.BRASS_DARK);
            } else {
                int col = Draw.rank(DEAL[i]);
                Draw.box(c, mid - half, cy, half * 2, ch, Draw.CARD, col);
                if (flip >= 1) {
                    c.icon(DEAL[i] == 3 ? Icon.relic("fabled") : Icon.shard(Draw.RANKS[DEAL[i]], 1), mid - 8, cy + ch / 2 - 10, 1f);
                    c.fill(mid - half + 2, cy + ch - 5, mid + half - 2, cy + ch - 3, Draw.alpha(col, 0.7));
                    if (i == DEAL.length - 1) {
                        Draw.sparkle(c, mid - half - 2, cy + 2, 3, col);
                        Draw.sparkle(c, mid + half + 1, cy + ch - 6, 3, col);
                    }
                }
            }
        }
        if (k >= 0.8f) Draw.pill(c, "guide.relicforge.ui.satchel.best", cardsX + 3 * 40 + 14, y + 66, Draw.rank(3));

        // The Slip, filed for Renown.
        int ry = y + h - 30;
        c.fill(x + 8, ry - 6, x + w - 8, ry - 5, Draw.FRAME);
        c.icon(Icon.of("research_slip"), x + 40, ry, 1f);
        Draw.arrow(c, x + 62, ry + 7, 40, Draw.MUTED, t);
        c.icon(Icon.of("ledger_board"), x + 110, ry, 1f);
        Draw.centred(c, "guide.relicforge.ui.satchel.renown", x + 170, ry + 4, Draw.BRASS_LIGHT);
        c.tip(x + 2, y + 2, w - 4, h - 40, "guide.relicforge.ui.satchel.tip");
    }
}
