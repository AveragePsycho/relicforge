package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Imprints (rf120): a bearer sprints across leaving glowing patches behind, which fade in turn; a
 * creature wanders onto a mine and it bursts. Underneath, the six marks swap one at a time.
 */
public final class ImprintDemo extends Anim {
    private static final String[] MARKS = {"cinders", "snare", "mine", "wellspring", "sanctum", "mire"};
    private static final int[] COLOURS = {0xFFE0524D, 0xFF9BE33A, 0xFFE8D25A, 0xFF5FD4E0, 0xFFF2C14E, 0xFF8A6A4A};
    private static final int ROUND = 120, LIFE = 50;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        float r = t % ROUND;
        int round = (int) (t / ROUND);
        int colour = COLOURS[round % COLOURS.length];
        int ground = y + h - 26;
        c.fill(x + 4, ground, x + w - 4, ground + 1, Draw.FRAME);

        // The patches left behind: one every 18 ticks of the run, each fading out over its life.
        int runEnd = 90;
        double px = x + 14 + (w - 100) * Math.min(1, r / runEnd);
        for (int k = 0; k * 18 < Math.min(r, runEnd); k++) {
            double age = r - k * 18;
            if (age > LIFE) continue;
            double a = 1 - age / LIFE;
            int cx = (int) (x + 14 + (w - 100) * (k * 18.0 / runEnd));
            int half = 12;
            c.fill(cx - half, ground - 3, cx + half, ground, Draw.alpha(colour, 0.35 + 0.5 * a));
            c.fill(cx - half + 3, ground - 5, cx + half - 3, ground - 3, Draw.alpha(Draw.lerp(colour, Draw.WHITE, 0.4), 0.7 * a));
            for (int m = 0; m < 3; m++) {
                int mx0 = cx - 8 + m * 8, rise = (int) ((t * 0.7 + k * 5 + m * 7) % 14);
                c.fill(mx0, ground - 6 - rise, mx0 + 2, ground - 4 - rise, Draw.alpha(colour, a * (1 - rise / 14.0)));
            }
        }

        // The bearer, running.
        int bx = (int) px;
        boolean step = ((int) (t / 4)) % 2 == 0;
        c.fill(bx - 3, ground - 20, bx + 3, ground - 9, 0xFF6A8AE0);
        c.fill(bx - 2, ground - 26, bx + 3, ground - 20, 0xFFE0C0A0);
        c.fill(bx - 3 + (step ? 0 : 2), ground - 9, bx - 1 + (step ? 0 : 2), ground, 0xFF3A4A80);
        c.fill(bx + 1 - (step ? 0 : 2), ground - 9, bx + 3 - (step ? 0 : 2), ground, 0xFF3A4A80);

        // A mine waits on the right; a creature walks onto it and it goes off.
        int mx = x + w - 30;
        boolean gone = r > 100;
        if (!gone) {
            c.fill(mx - 3, ground - 3, mx + 3, ground, 0xFFE8D25A);
            if ((int) (t / 6) % 2 == 0) c.fill(mx - 1, ground - 5, mx + 1, ground - 3, Draw.WHITE);
        }
        double cxp = mx + 26 - Math.min(26, Math.max(0, (r - 60) * 0.65));
        if (r < 104) {
            int ex = (int) cxp;
            c.fill(ex - 4, ground - 14, ex + 4, ground - 4, 0xFF6A5A70);
            c.fill(ex - 3, ground - 18, ex + 3, ground - 14, 0xFF8A7A90);
            c.fill(ex - 2, ground - 16, ex - 1, ground - 15, Draw.BAD);
            c.fill(ex + 1, ground - 16, ex + 2, ground - 15, Draw.BAD);
            c.fill(ex - 3, ground - 4, ex - 1, ground, 0xFF5A4A60);
            c.fill(ex + 1, ground - 4, ex + 3, ground, 0xFF5A4A60);
        }
        if (r > 100 && r < 114) {
            int s = (int) ((r - 100) * 1.6);
            c.fill(mx - s, ground - s, mx + s, ground, Draw.alpha(0xFFFFE08A, 1 - (r - 100) / 14.0));
        }

        int n = round % MARKS.length;
        c.fill(x + 4, y + 3, x + 12, y + 11, colour);
        c.text("guide.relicforge.sig.imprint." + MARKS[n], x + 16, y + 3, Draw.TEXT);
    }
}
