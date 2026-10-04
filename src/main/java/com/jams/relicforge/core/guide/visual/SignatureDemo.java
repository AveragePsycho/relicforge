package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Signatures in motion. First an affliction: each bolt that lands adds a stack on the target, the
 * slow grows with them, and at full stacks they shatter in a burst. Then a blessing: each blow the
 * smith takes adds a stack of ward on them, and full stacks guard the next hit.
 */
public final class SignatureDemo extends Anim {
    private static final int MAX = 5, HALF = 150;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        boolean blessing = (int) (t / HALF) % 2 == 1;
        float r = t % HALF;
        int caster = x + 40, target = x + 186, ground = y + 96;
        c.fill(x + 4, ground, x + w - 4, ground + 1, 0xFF3A3150);
        Draw.player(c, caster, ground, 32);
        int stacks = Math.min(MAX, (int) (r / 22));
        boolean burst = r >= MAX * 22 && r < MAX * 22 + 14;
        if (r >= MAX * 22) stacks = 0;
        String title = blessing ? "guide.relicforge.ui.sig.blessing" : "guide.relicforge.ui.sig.affliction";
        c.text(title, x + 4, y + 4, blessing ? 0xFFFF55FF : 0xFF55FFFF);
        if (!blessing) {
            // The target: something shaped like trouble.
            c.fill(target - 7, ground - 30, target + 7, ground - 12, 0xFF6A5A70);
            c.fill(target - 5, ground - 38, target + 5, ground - 30, 0xFF8A7A90);
            c.fill(target - 3, ground - 35, target - 1, ground - 33, Draw.BAD);
            c.fill(target + 1, ground - 35, target + 3, ground - 33, Draw.BAD);
            c.fill(target - 6, ground - 12, target - 2, ground, 0xFF5A4A60);
            c.fill(target + 2, ground - 12, target + 6, ground, 0xFF5A4A60);
            if (stacks > 0) c.fill(target - 8, ground - 39, target + 9, ground, Draw.alpha(0xFFBDEBFF, 0.08 * stacks));
            // A bolt in flight.
            float b = r % 22;
            if (r < MAX * 22 && b < 12) {
                int bx = caster + 10 + (int) ((target - caster - 18) * b / 12f);
                c.fill(bx - 6, ground - 21, bx, ground - 19, 0x80BDEBFF);
                Draw.disc(c, bx + 1, ground - 20, 2.5, 0xFFBDEBFF);
            }
            pips(c, target, ground - 50, stacks, 0xFF55FFFF);
            if (stacks > 0) Draw.centred(c, "guide.relicforge.ui.sig.slowed", target, ground - 64, 0xFFBDEBFF, stacks * 12 + "%");
            if (burst) {
                float f = (r - MAX * 22) / 14f;
                for (int k = 0; k < 10; k++) {
                    double a = k * Math.PI / 5;
                    int px = target + (int) (Math.cos(a) * 24 * f), py = ground - 22 + (int) (Math.sin(a) * 18 * f);
                    c.fill(px - 1, py - 1, px + 2, py + 2, Draw.alpha(0xFFBDEBFF, 1 - f));
                }
                Draw.pill(c, "guide.relicforge.ui.sig.shatter", target, ground - 64, Draw.WHITE);
            }
        } else {
            // Blows land on the smith; ward builds around them.
            float b = r % 22;
            if (r < MAX * 22 && b < 10) {
                int sx = target - 40 - (int) ((target - caster - 60) * b / 10f);
                c.fill(sx, ground - 22, sx + 8, ground - 18, Draw.BAD);
            }
            if (stacks > 0) Draw.ring(c, caster, ground - 16, 14 + stacks, Draw.alpha(0xFFFF55FF, 0.25 + 0.1 * stacks), 1);
            pips(c, caster, ground - 50, stacks, 0xFFFF55FF);
            if (stacks > 0) Draw.centred(c, "guide.relicforge.ui.sig.warded", caster, ground - 64, 0xFFFF9BFF, stacks * 6 + "%");
            if (burst) {
                Draw.ring(c, caster, ground - 16, 24, Draw.WHITE, 2);
                Draw.pill(c, "guide.relicforge.ui.sig.guard", caster + 40, ground - 64, Draw.WHITE);
            }
            c.icon(Icon.relic("fabled"), target - 8, ground - 24, 1);
            c.text("guide.relicforge.ui.sig.equipped", target - 30, ground + 4, Draw.MUTED);
        }
    }

    private static void pips(Canvas c, int cx, int y, int stacks, int col) {
        for (int i = 0; i < MAX; i++) {
            int px = cx - MAX * 4 + i * 8;
            c.fill(px, y, px + 6, y + 6, i < stacks ? col : 0xFF2A2433);
        }
    }
}
