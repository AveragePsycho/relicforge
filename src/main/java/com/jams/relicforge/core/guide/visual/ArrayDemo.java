package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * A carved array at work, side on: a relic is set in the face as its focus, Mana is poured in until the
 * grooves run full, then a creature walks into the ward; the block jolts out of the wall, the focus's hit
 * lands, grit flies, and the grooves drain by the cost.
 */
public final class ArrayDemo extends Anim {
    private static final int SET = 30, POUR = 60, WALK = 70, HIT = 30, ROUND = SET + POUR + WALK + HIT + 20;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        int ground = y + h - 12;
        c.fill(x, ground, x + w, ground + 2, 0xFF4A4038);
        // The wall: three stone blocks, the middle one carved on its right face.
        int bx = x + 24, bs = 30, by = ground - bs * 2;
        float hitT = t - SET - POUR - WALK;
        float jolt = hitT >= 0 && hitT < 8 ? (float) Math.sin(hitT / 8 * Math.PI) * 5 : 0;
        for (int k = 0; k < 3; k++) {
            int top = ground - bs * (k + 1);
            int off = k == 1 ? Math.round(jolt) : 0;
            c.fill(bx + off, top, bx + bs + off, top + bs, k == 1 ? 0xFF7A7672 : 0xFF6A6662);
            Draw.outline(c, bx + off, top, bs, bs, 0xFF4E4A46);
        }
        int fx = bx + bs + Math.round(jolt), fy = ground - bs * 2;
        // Grooves on the face, seen edge on as notches, filling from the bottom as charge is poured.
        float charge = t < SET ? 0 : t < SET + POUR ? (t - SET) / POUR : hitT < 4 ? 1 : 0.7f;
        int col = 0xFF6FA8FF;
        for (int g = 0; g < 6; g++) {
            int gy = fy + 3 + g * 4;
            boolean full = (6 - g) / 6f <= charge;
            c.fill(fx - 3, gy, fx, gy + 2, full ? col : 0xFF2C2A28);
        }
        // The focus, set into the face.
        float drop = Math.min(1, t / SET);
        int iy = (int) (y + 2 + (fy + 8 - y - 2) * (drop * drop));
        c.icon(Icon.relic("rare"), fx - 4, iy, 0.6f);
        if (t >= SET && t < SET + POUR) {
            Draw.pill(c, "guide.relicforge.ui.rune.pour", x + w - 50, y + 4, Draw.MANA);
            for (int d = 0; d < 4; d++) {
                float ph = ((t + d * 5) % 20) / 20f;
                c.fill(fx + 14 - (int) (ph * 10), y + 22 + (int) (ph * (fy - y - 10)), fx + 16 - (int) (ph * 10), y + 25 + (int) (ph * (fy - y - 10)), Draw.alpha(Draw.MANA, 1 - ph));
            }
        }
        Draw.bar(c, x + 4, y + 4, 14, 3, charge, Draw.MANA);
        // The ward: a dashed ring out from the face.
        int wardR = 54;
        Draw.dashedRing(c, fx, ground - 14, wardR, 14, 0x70E8D25A, time(partial) * 0.05f);
        // The creature walks in from the right; the hit throws it back.
        if (t >= SET + POUR) {
            float wt = t - SET - POUR;
            double cx = x + w - 10 - Math.min(wt, WALK) / WALK * (x + w - 10 - (fx + wardR - 6));
            if (hitT >= 0) cx += Math.min(1, hitT / 10) * 22;
            int zx = (int) cx;
            boolean struck = hitT >= 0 && hitT < 12;
            int body = struck ? 0xFFE0524D : 0xFF4E7A44;
            c.fill(zx - 4, ground - 26, zx + 4, ground - 10, body);
            c.fill(zx - 3, ground - 32, zx + 3, ground - 26, struck ? 0xFFF08070 : 0xFF6A9A5A);
            c.fill(zx - 4, ground - 10, zx - 1, ground, 0xFF3A4E7A);
            c.fill(zx + 1, ground - 10, zx + 4, ground, 0xFF3A4E7A);
            c.fill(zx - 10, ground - 24, zx - 4, ground - 21, 0xFF6A9A5A);
            if (hitT >= 0 && hitT < 6) {
                Draw.line(c, fx + 2, fy + 14, zx - 4, ground - 20, 0xFFFFE8B0, 2);
                Draw.sparkle(c, zx - 4, ground - 20, 6, Draw.WHITE);
            }
            if (hitT >= 0 && hitT < 20) {
                float k = hitT / 20;
                for (int q = 0; q < 5; q++) {
                    int px = (int) (fx + 2 + k * (10 + q * 6)), py = (int) (fy + 10 + q * 3 - k * 16 + k * k * 30);
                    c.fill(px, py, px + 2, py + 2, Draw.alpha(0xFF8A867E, 1 - k));
                }
            }
        }
    }
}
