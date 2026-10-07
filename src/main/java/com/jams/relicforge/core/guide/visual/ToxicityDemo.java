package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.Toxicity;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The toxicity meter (rf114): draught after draught tops it up, and it drains between them; the one that pushes it
 * past the cap poisons the drinker, and a restorative drunk then does nothing until it drains back under.
 */
public final class ToxicityDemo extends Anim {
    /** When each draught is drunk, and how toxic it is. */
    private static final int[] AT = {10, 50, 90, 130, 175};
    private static final double[] DOSE = {28, 30, 26, 34, 6};
    private static final int ROUND = 330;
    private static final double DRAIN = 0.1;

    /** The meter at time {@code t}. */
    private static double level(float t) {
        double v = 0, last = 0;
        for (int i = 0; i < AT.length; i++) {
            if (t < AT[i]) break;
            v = Math.max(0, v - (AT[i] - last) * DRAIN) + DOSE[i];
            last = AT[i];
        }
        return Math.max(0, v - (t - last) * DRAIN);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        double v = level(t);
        boolean poisoned = Toxicity.poisoned(v);
        // The meter, with the cap marked.
        int mx = x + 14, my = y + 40, mw = 220;
        double full = Toxicity.CAP * 1.4;
        Draw.box(c, mx, my, mw, 12, Draw.DEEP, Draw.FRAME);
        int fill = (int) Math.round(Math.min(1, v / full) * mw);
        int col = poisoned ? ((int) (t / 4) % 2 == 0 ? 0xFF9ACD32 : 0xFF6E8C3A) : 0xFF7CA040;
        c.fill(mx, my, mx + fill, my + 12, col);
        int cap = mx + (int) Math.round(Toxicity.CAP / full * mw);
        c.fill(cap, my - 6, cap + 1, my + 18, Draw.BAD);
        c.scaled("guide.relicforge.ui.alchemy.cap", cap - 6, my - 14, 0.6f, Draw.BAD);
        c.scaled("guide.relicforge.ui.alchemy.toxicity", mx, my - 14, 0.7f, 0xFF9ACD5A);
        // Each draught: a flask that flies into the meter.
        for (int i = 0; i < AT.length; i++) {
            float k = (t - AT[i] + 12) / 12f;
            if (k < 0 || k > 1.4) continue;
            boolean restore = i == AT.length - 1;
            int fx = x + 30 + i * 40, fy = y + 104 - (int) (Math.min(1, k) * 40);
            if (k <= 1) AlchemyArt.flask(c, fx, fy, restore ? AlchemyArt.HEALTH : AlchemyArt.MANA, 1 - k * 0.8, false);
            else Draw.sparkle(c, fx, my + 6, 4, Draw.WHITE);
        }
        for (int i = 0; i < AT.length; i++) {
            if (t < AT[i]) AlchemyArt.flask(c, x + 30 + i * 40, y + 104, i == AT.length - 1 ? AlchemyArt.HEALTH : AlchemyArt.MANA, 1, false);
        }
        // The drinker, swaying and green about the gills while poisoned; bubbles rise off the meter.
        int sway = poisoned ? (int) Math.round(Math.sin(t * 0.3) * 2) : 0;
        Draw.player(c, x + 226 + sway, y + 118, 40);
        if (poisoned) {
            c.fill(x + 225 + sway, y + 84, x + 228 + sway, y + 88, 0xFF9ACD32);
            for (int b = 0; b < 5; b++) {
                int bx = mx + 10 + (b * 47) % Math.max(1, fill - 10), byy = my - 2 - (int) ((t * 0.6 + b * 7) % 14);
                c.fill(bx, byy, bx + 2, byy + 2, 0xC09ACD32);
            }
        }
        if (poisoned) {
            Draw.pill(c, "guide.relicforge.ui.alchemy.poisoned", x + 124, y + 64, Draw.BAD);
            if (t >= AT[AT.length - 1]) {
                AlchemyArt.small(c, "guide.relicforge.ui.alchemy.no_restore", x + 124, y + 78, 0.6f, Draw.MUTED);
                Draw.cross(c, x + 30 + (AT.length - 1) * 40 - 2, y + 88, Draw.BAD);
            }
        } else if (t > AT[AT.length - 1] + 40) {
            Draw.pill(c, "guide.relicforge.ui.alchemy.drained", x + 124, y + 64, Draw.GOOD);
        }
    }
}
