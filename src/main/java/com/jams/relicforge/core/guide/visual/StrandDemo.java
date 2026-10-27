package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Walking the Strands (guide pass 2026-10-27, Q5 A; expansion 4.1 and 4.4): a figure walks a Strand from one knot to the
 * next. Cut its fibre and the gap grows back in a few minutes, and a Splicer comes to mend it, you included. Hover the
 * knot, the gap and the Splicer.
 */
public final class StrandDemo extends Anim {
    private static final int PERIOD = 260;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), ph = t % PERIOD;
        StrandArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        int sy = y + 70, th = 14;
        StrandArt.strand(c, x + 24, x + w - 24, sy, th);
        // Knots at each end: an anchor post with an island under it.
        for (int kx : new int[] {x + 18, x + w - 18}) {
            c.fill(kx - 7, sy - 8, kx + 7, sy + th + 8, StrandArt.BIND);
            c.fill(kx - 10, sy + th + 8, kx + 10, sy + th + 14, 0xFFDCD9A0);
            c.tip(kx - 10, sy - 8, 20, th + 22, "guide.relicforge.ui.strand.knot.tip");
        }
        // A gap cut in the fibre, filling back in.
        int gx = x + w / 2 + 20;
        boolean cut = ph > 70 && ph < 230;
        if (cut) {
            double back = Math.max(0, (ph - 150) / 80.0);
            int gw = (int) (12 * (1 - back));
            c.fill(gx, sy - 2, gx + gw, sy + th + 2, StrandArt.VOID);
            c.tip(gx - 2, sy - 2, 16, th + 4, "guide.relicforge.ui.strand.gap.tip");
        }
        // The walker: out along the top, stops at the gap to cut it, steps back.
        double f = ph < 70 ? ph / 70.0 : 1;
        int px = (int) (x + 30 + (gx - 34 - x) * f);
        Draw.player(c, px, sy, 20);
        // A Splicer walks in from the far knot once it's cut, to mend it.
        if (cut) {
            double g = Math.min(1, (ph - 80) / 60.0);
            int sx = (int) (x + w - 30 - (x + w - 30 - gx - 16) * g);
            splicer(c, sx, sy, t);
            c.tip(sx - 5, sy - 22, 10, 22, "guide.relicforge.ui.strand.splicer.tip");
        }
    }

    /** A Splicer: a Facsimile in line-crew dress, shears in hand. */
    private static void splicer(Canvas c, int x, int y, float t) {
        int bob = (int) Math.round(Math.sin(t * 0.3));
        c.fill(x - 3, y - 20 + bob, x + 3, y - 14 + bob, 0xFFB8B0A8);
        c.fill(x - 1, y - 18 + bob, x + 1, y - 16 + bob, 0xFF101010);
        c.fill(x - 4, y - 14, x + 4, y - 6, 0xFFE8A020);
        c.fill(x - 3, y - 6, x - 1, y, 0xFF3A3A44);
        c.fill(x + 1, y - 6, x + 3, y, 0xFF3A3A44);
        c.fill(x - 7, y - 12, x - 4, y - 10, 0xFFB0B4BC);
    }
}
