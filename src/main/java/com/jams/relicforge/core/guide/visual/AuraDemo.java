package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Aura signatures against the aura delivery (rf121), side by side. Left, the delivery: a dome switched
 * on and off, draining a mana bar while on and flashing everything inside once a second. Right, the
 * signature: only a faint ring on the ground, always there and free, where a creature's blow misses and
 * an arrow turns aside.
 */
public final class AuraDemo extends Anim {
    private static final int GOLD = 0xFFF2C14E, MANA = 0xFF5F8AE0, FOE = 0xFF6A5A70;
    private static final int ROUND = 120;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int half = (w - 12) / 2;
        delivery(c, x + 4, y + 4, half, h - 8, t);
        signature(c, x + 8 + half, y + 4, half, h - 8, t);
    }

    private static void delivery(Canvas c, int x, int y, int w, int h, float t) {
        c.fill(x, y, x + w, y + h, 0x18FFFFFF);
        c.text("guide.relicforge.sig.aura.delivery", x + 4, y + 3, Draw.EMBER);
        float r = t % ROUND;
        boolean on = r < 80;
        int ground = y + h - 22, cx = x + w / 2;
        c.fill(x + 2, ground, x + w - 2, ground + 1, 0xFF3A3150);
        int radius = Math.min(w / 2 - 6, 30);
        if (on) {
            // A dome: rows narrowing toward the top.
            for (int row = 0; row < radius; row += 2) {
                int span = (int) Math.round(Math.sqrt(radius * radius - row * row));
                c.fill(cx - span, ground - row - 2, cx + span, ground - row, Draw.alpha(GOLD, 0.12));
            }
            c.fill(cx - radius, ground - 1, cx + radius, ground, Draw.alpha(GOLD, 0.7));
        }
        figure(c, cx, ground, 0xFF6A8AE0);
        boolean pulse = on && (int) r % 20 < 4;
        foe(c, cx - radius + 6, ground, pulse);
        foe(c, cx + radius - 8, ground, pulse);
        // Mana drains while it's on, refills while it's off.
        double mana = on ? 1 - r / 80.0 * 0.7 : 0.3 + (r - 80) / 40.0 * 0.7;
        int bw = w - 8;
        c.fill(x + 4, y + h - 14, x + 4 + bw, y + h - 11, 0xC0000000);
        c.fill(x + 4, y + h - 14, x + 4 + (int) (bw * mana), y + h - 11, MANA);
        c.text(on ? "guide.relicforge.sig.aura.on" : "guide.relicforge.sig.aura.off", x + 4, y + h - 9, on ? Draw.TEXT : Draw.MUTED);
        if (pulse) c.text("guide.relicforge.sig.aura.hit", x + 4, y + 14, Draw.BAD);
    }

    private static void signature(Canvas c, int x, int y, int w, int h, float t) {
        c.fill(x, y, x + w, y + h, 0x18FFFFFF);
        c.text("guide.relicforge.sig.aura.signature", x + 4, y + 3, Draw.EMBER);
        float r = t % ROUND;
        int ground = y + h - 22, cx = x + w / 2;
        c.fill(x + 2, ground, x + w - 2, ground + 1, 0xFF3A3150);
        int radius = Math.min(w / 2 - 6, 22);
        // Only a faint edge on the ground, breathing a little.
        double glow = 0.35 + 0.15 * Math.sin(t * 0.15);
        c.fill(cx - radius, ground - 1, cx - radius + 3, ground, Draw.alpha(GOLD, glow));
        c.fill(cx + radius - 3, ground - 1, cx + radius, ground, Draw.alpha(GOLD, glow));
        c.fill(cx - radius + 3, ground, cx + radius - 3, ground + 1, Draw.alpha(GOLD, glow * 0.6));
        figure(c, cx, ground, 0xFF6A8AE0);
        // A creature walks in and swings; the blow misses.
        int fx = (int) (cx + radius + 14 - Math.min(radius + 4, Math.max(0, r - 10) * 0.6));
        boolean swing = r > 50 && r < 70;
        foe(c, fx, ground, false);
        if (swing) {
            c.fill(fx - 6, ground - 12, fx - 4, ground - 10, Draw.WHITE);
            c.fill(fx - 10, ground - 16, fx - 7, ground - 13, Draw.alpha(0xFFB0B0B0, 0.7));
            c.text("guide.relicforge.sig.aura.miss", x + 4, y + 14, Draw.GOOD);
        }
        // An arrow comes from the left and turns aside at the edge.
        double ar = (r + 40) % ROUND;
        int ay = ground - 14;
        int edge = cx - radius;
        if (ar < 30) {
            int ax = (int) (x + 4 + (edge - x - 4) * ar / 30.0);
            c.fill(ax - 5, ay, ax, ay + 1, 0xFFB08A5A);
            c.fill(ax, ay - 1, ax + 1, ay + 2, Draw.WHITE);
        } else if (ar < 50) {
            double k = (ar - 30) / 20.0;
            int ax = (int) (edge - k * 14), by = (int) (ay - k * 10 + k * k * 18);
            c.fill(ax, by, ax + 5, by + 1, Draw.alpha(0xFFB08A5A, 1 - k * 0.6));
        }
        c.text("guide.relicforge.sig.aura.always", x + 4, y + h - 9, Draw.GOOD);
    }

    private static void figure(Canvas c, int cx, int ground, int colour) {
        c.fill(cx - 3, ground - 20, cx + 3, ground - 9, colour);
        c.fill(cx - 2, ground - 26, cx + 3, ground - 20, 0xFFE0C0A0);
        c.fill(cx - 3, ground - 9, cx - 1, ground, 0xFF3A4A80);
        c.fill(cx + 1, ground - 9, cx + 3, ground, 0xFF3A4A80);
    }

    private static void foe(Canvas c, int ex, int ground, boolean hit) {
        int body = hit ? Draw.lerp(FOE, Draw.BAD, 0.7) : FOE;
        c.fill(ex - 4, ground - 14, ex + 4, ground - 4, body);
        c.fill(ex - 3, ground - 18, ex + 3, ground - 14, 0xFF8A7A90);
        c.fill(ex - 2, ground - 16, ex - 1, ground - 15, Draw.BAD);
        c.fill(ex + 1, ground - 16, ex + 2, ground - 15, Draw.BAD);
        c.fill(ex - 3, ground - 4, ex - 1, ground, 0xFF5A4A60);
        c.fill(ex + 1, ground - 4, ex + 3, ground, 0xFF5A4A60);
    }
}
