package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The three forms side by side (rf114): a draught raised and drunk, its effect rising off the drinker; a splash
 * flask lobbed into two creatures and bursting over both; an oiled blade swung at one, each blow laying a stack.
 */
public final class FormsDemo extends Anim {
    private static final int ROUND = 100;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        int ground = y + h - 14;
        String[] forms = {"draught", "splash", "oil"};
        for (int f = 0; f < 3; f++) {
            int cx = x + 41 + f * 83;
            Draw.pill(c, "guide.relicforge.ui.alchemy.form." + forms[f], cx, y + 4, Draw.EMBER);
            c.fill(cx - 38, ground, cx + 38, ground + 2, 0xFF4A4038);
            if (f > 0) c.fill(cx - 42, y + 18, cx - 41, ground, Draw.FRAME);
        }
        draught(c, x + 41, ground, t);
        splash(c, x + 124, ground, t);
        oil(c, x + 207, ground, t);
    }

    /** Raised to the lips, drunk, and the effect rises off them. */
    private static void draught(Canvas c, int cx, int ground, float t) {
        int px = cx - 6;
        Draw.player(c, px, ground, 40);
        float lift = Math.min(1, t / 20f);
        boolean drinking = t >= 20 && t < 50;
        double fill = drinking ? 1 - (t - 20) / 30.0 : t >= 50 ? 0 : 1;
        int fx = px + 8 - (int) (lift * 2), fy = ground - 16 - (int) (lift * 14);
        if (t < 60) AlchemyArt.flask(c, fx + 4, fy, AlchemyArt.MANA, Math.max(0, fill), false);
        if (t >= 50) {
            float k = (t - 50) / 50f;
            for (int i = 0; i < 6; i++) {
                int sx = px - 10 + i * 4, sy = ground - 20 - (int) (k * 30) - (i % 3) * 5;
                c.fill(sx, sy, sx + 2, sy + 2, Draw.alpha(Draw.MANA, 1 - k));
            }
            Draw.bar(c, cx + 14, ground - 44, 4, 30, 0, Draw.MANA);
            int bh = (int) Math.round(Math.min(1, k * 2) * 30);
            c.fill(cx + 14, ground - 14 - bh, cx + 18, ground - 14, Draw.MANA);
            Draw.plus(c, cx + 16, ground - 50, Draw.MANA);
        }
    }

    /** Lobbed in an arc; it bursts over both creatures. */
    private static void splash(Canvas c, int cx, int ground, float t) {
        int px = cx - 26;
        Draw.player(c, px, ground, 40);
        int tx = cx + 20;
        float burst = t - 30;
        boolean hit = burst >= 0 && burst < 40;
        AlchemyArt.creature(c, tx - 6, ground, AlchemyArt.ROT, hit ? 0.6 - burst / 70 : 0);
        AlchemyArt.creature(c, tx + 16, ground, AlchemyArt.ROT, hit ? 0.6 - burst / 70 : 0);
        if (t < 30) {
            float k = t / 30f;
            int fx = (int) (px + 6 + (tx + 4 - px - 6) * k), fy = (int) (ground - 30 - Math.sin(k * Math.PI) * 26 + k * 12);
            AlchemyArt.flask(c, fx, fy, AlchemyArt.ROT, 0.8, false);
        } else if (burst < 40) {
            float k = burst / 40f;
            Draw.ring(c, tx + 5, ground - 16, 4 + k * 20, Draw.alpha(AlchemyArt.ROT, 1 - k), 1);
            AlchemyArt.mist(c, tx + 5, ground - 18, AlchemyArt.ROT, k, 14);
            for (int g = 0; g < 5; g++) c.fill(tx + 5 + (g - 2) * (int) (k * 8), ground - 18 + (int) (k * k * 16), tx + 7 + (g - 2) * (int) (k * 8),
                    ground - 16 + (int) (k * k * 16), Draw.alpha(0xFFBFE0F0, 1 - k));
        }
    }

    /** An oiled blade, swung three times; each blow lays a stack on the creature. */
    private static void oil(Canvas c, int cx, int ground, float t) {
        int px = cx - 18;
        Draw.player(c, px, ground, 40);
        int tx = cx + 22;
        int blows = (int) Math.min(3, t / 25);
        float swing = (t % 25) / 25f;
        boolean striking = t < 75 && swing > 0.5 && swing < 0.75;
        AlchemyArt.creature(c, tx, ground, Draw.BAD, striking ? 0.5 : 0);
        // The blade: an arc from raised to forward, its edge wet with oil.
        double a = t < 75 ? -1.2 + Math.min(1, swing * 1.6) * 1.9 : -1.2;
        int hx = px + 6, hy = ground - 22;
        int ex = hx + (int) Math.round(Math.cos(a) * 18), ey = hy + (int) Math.round(Math.sin(a) * 18);
        Draw.line(c, hx, hy, ex, ey, 0xFFD8DCE0, 2);
        Draw.line(c, hx + (ex - hx) / 3, hy + (ey - hy) / 3, ex, ey, Draw.alpha(AlchemyArt.VERDANT, 0.9), 1);
        if ((int) (t / 4) % 3 == 0) c.fill(ex - 1, ey + 2, ex + 1, ey + 4, AlchemyArt.VERDANT);
        // The stacks over the creature.
        int shown = t < 75 ? blows + (swing > 0.6 ? 1 : 0) : 3;
        for (int s = 0; s < 3; s++) {
            int sx = tx - 9 + s * 7, sy = ground - 42;
            c.fill(sx, sy, sx + 5, sy + 5, s < shown ? AlchemyArt.VERDANT : 0xFF2A2A2A);
        }
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.stacks", tx - 2, ground - 50, 0.5f, Draw.MUTED);
    }
}
