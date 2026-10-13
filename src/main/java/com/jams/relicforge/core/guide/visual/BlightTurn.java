package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * How the Blight takes a creature (rf314): on the left a creature wanders onto a Hive's veins, a clock fills while it
 * lingers, and it turns; on the right the four mutation attacks, one at a time, each with the tell that comes first
 * (a glob's arc, a limb drawn back, a beam's aim line, threads thrown).
 */
public final class BlightTurn extends Anim {
    private static final int PERIOD = 200;
    private static final String[] TELLS = {"resin", "reach", "core", "tether"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, 122, h - 4);
        float t = time(partial), ph = t % PERIOD;
        int left = 124, ground = y + h - 26;
        BlightArt.ground(c, x + 4, x + left, ground, y + h - 4);
        BlightArt.heart(c, x + left - 22, ground, t);
        BlightArt.vein(c, x + left - 32, x + 20, ground + 1, t);
        // The creature walks in, lingers while the clock fills, and turns.
        double walk = Math.min(1, ph / 50.0), turn = Math.max(0, Math.min(1, (ph - 60) / 100.0));
        int cx = x + 14 + (int) Math.round(walk * 46);
        BlightArt.creature(c, cx, ground, turn < 1 ? turn * 0.6 : 1, 1, ph < 50 ? t : 0);
        int clockX = x + 60, clockY = y + 22;
        Draw.ring(c, clockX, clockY, 9, Draw.FRAME, 2);
        double share = Math.max(0, Math.min(1, (ph - 50) / 110.0));
        for (int i = 0; i < 40 * share; i++) {
            double a = -Math.PI / 2 + Math.PI * 2 * i / 40;
            c.fill((int) Math.round(clockX + Math.cos(a) * 9) - 1, (int) Math.round(clockY + Math.sin(a) * 9) - 1,
                    (int) Math.round(clockX + Math.cos(a) * 9) + 1, (int) Math.round(clockY + Math.sin(a) * 9) + 1, BlightArt.TEAL);
        }
        Draw.centred(c, "guide.relicforge.ui.blight.linger", clockX, clockY + 13, share >= 1 ? BlightArt.TEAL : Draw.MUTED);
        c.tip(clockX - 12, clockY - 12, 24, 34, "guide.relicforge.ui.blight.linger.tip");
        if (share >= 1) Draw.centred(c, "guide.relicforge.ui.blight.taken", x + 60, y + 4, BlightArt.TEAL);

        // The mutation attacks: one lit at a time, each drawn with its tell.
        int rx = x + left + 6, rw = w - left - 10;
        c.fill(rx - 2, y + 4, rx - 1, y + h - 4, Draw.FRAME);
        c.text("guide.relicforge.ui.blight.tells", rx + 2, y + 4, Draw.EMBER);
        int lit = (int) (t / 50) % TELLS.length;
        for (int i = 0; i < TELLS.length; i++) {
            int ry = y + 18 + i * 25;
            if (c.hovering(rx, ry - 2, rw, 24)) lit = i;
        }
        for (int i = 0; i < TELLS.length; i++) {
            int ry = y + 18 + i * 25;
            boolean on = i == lit;
            if (on) c.fill(rx, ry - 2, rx + rw, ry + 22, Draw.alpha(BlightArt.TEAL, 0.14));
            float lt = on ? (t % 50) / 50f : 0.6f;
            glyph(c, i, rx + 4, ry, lt);
            c.text("guide.relicforge.ui.blight.tell." + TELLS[i], rx + 36, ry + 1, on ? Draw.WHITE : BlightArt.TEAL);
            c.text("guide.relicforge.ui.blight.tell." + TELLS[i] + ".how", rx + 36, ry + 11, on ? Draw.TEXT : Draw.MUTED);
            c.tip(rx, ry - 2, rw, 24, "guide.relicforge.ui.blight.tell." + TELLS[i] + ".tip");
        }
    }

    /** A 28 by 20 picture of one attack and its tell, {@code p} 0..1 through it. */
    private static void glyph(Canvas c, int kind, int x, int y, float p) {
        c.fill(x, y, x + 28, y + 20, 0x40000000);
        int sy = y + 15;
        c.fill(x + 2, sy - 6, x + 6, sy, BlightArt.CHITIN);
        c.fill(x + 3, sy - 5, x + 4, sy - 4, BlightArt.TEAL);
        Draw.player(c, x + 24, sy + 2, 12);
        switch (kind) {
            case 0 -> { // Resin: a glob in an arc
                double gx = x + 6 + p * 17, gy = sy - 4 - Math.sin(p * Math.PI) * 9;
                Draw.disc(c, gx, gy, 1.6, BlightArt.RESIN);
            }
            case 1 -> { // Reach: drawn back, then whipped out
                int len = p < 0.5 ? 2 : (int) (2 + (p - 0.5) * 2 * 14);
                c.fill(x + 6, sy - 4, x + 6 + len, sy - 3, BlightArt.SHEEN);
                if (p < 0.5) c.fill(x + 1, sy - 8, x + 3, sy - 6, Draw.WARN);
            }
            case 2 -> { // Core: an aim line, then the beam
                if (p < 0.6) for (int i = 6; i < 22; i += 3) c.fill(x + i, sy - 4, x + i + 1, sy - 3, Draw.alpha(Draw.BAD, 0.8));
                else c.fill(x + 6, sy - 5, x + 23, sy - 2, Draw.alpha(BlightArt.ICHOR, 0.9));
            }
            default -> { // Tether: threads thrown, then a reel
                int len = (int) (Math.min(1, p * 1.6) * 16);
                c.fill(x + 6, sy - 5, x + 6 + len, sy - 4, BlightArt.TEAL);
                c.fill(x + 6, sy - 3, x + 6 + len, sy - 2, Draw.alpha(BlightArt.TEAL, 0.6));
            }
        }
    }
}
