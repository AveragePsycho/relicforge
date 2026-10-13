package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Opening a Breach (rf318): a Breach Key is used on the Breach Gate, a seal frame grows around the gate by itself, a
 * minute's clock starts, and a crouching player sinks through it. Steps along the bottom; the key and gate name
 * themselves under the mouse.
 */
public final class BreachDemo extends Anim {
    private static final int PERIOD = 220;
    private static final String[] STEPS = {"key", "open", "crouch"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 22);
        float t = time(partial), ph = t % PERIOD;
        int step = ph < 60 ? 0 : ph < 140 ? 1 : 2;
        int cx = x + w / 2, ground = y + 86;
        BlightArt.ground(c, x + 2, x + w - 2, ground, ground + 4);
        // The seal frame grows block by block round the gate.
        float grow = step == 0 ? 0 : Math.min(1, (ph - 60) / 40f);
        int blocks = (int) (grow * 10);
        int[][] frame = {{-3, 0}, {-3, 1}, {-3, 2}, {-2, 3}, {-1, 3}, {0, 3}, {1, 3}, {2, 2}, {2, 1}, {2, 0}};
        for (int i = 0; i < blocks; i++) {
            int bx = cx - 6 + frame[i][0] * 12, by = ground - 12 - frame[i][1] * 12;
            c.fill(bx, by, bx + 12, by + 12, BlightArt.CHITIN);
            Draw.outline(c, bx, by, 12, 12, BlightArt.SHEEN);
            c.fill(bx + 5, by + 5, bx + 7, by + 7, Draw.alpha(BlightArt.TEAL, 0.5 + 0.5 * Math.sin(t * 0.2 + i)));
        }
        // The gate itself.
        int gx = cx - 6, gy = ground - 12;
        c.fill(gx, gy, gx + 12, ground, 0xFF2A0F3A);
        Draw.outline(c, gx, gy, 12, 12, 0xFF8A3AC8);
        if (step > 0) {
            Draw.disc(c, cx, gy - 14, 10, Draw.alpha(BlightArt.TEAL, 0.25 + 0.15 * Math.sin(t * 0.3)));
            Draw.dashedRing(c, cx, gy - 14, 13, 13, BlightArt.TEAL, t * 0.5f);
        }
        c.icon(Icon.of("breach_gate"), gx - 2, gy - 2, 1);
        // The key, carried to the gate and used up.
        if (step == 0) {
            double f = Math.min(1, ph / 45.0);
            Draw.player(c, x + 30 + (int) (f * (gx - x - 44)), ground, 24);
            c.icon(Icon.of("breach_key"), x + 34 + (int) (f * (gx - x - 44)), ground - 34, 1);
        }
        if (step == 1) {
            int secs = 60 - (int) ((ph - 60) / 80f * 4);
            c.text("=0:" + String.format("%02d", secs), cx + 34, gy - 8, Draw.WARN);
            Draw.player(c, gx - 20, ground, 24);
        }
        if (step == 2) {
            float sink = Math.min(1, (ph - 140) / 50f);
            if (sink < 0.9f) Draw.player(c, cx, gy, Math.max(8, (int) (24 * (1 - sink))));
            else Draw.sparkle(c, cx, gy - 4, 4, BlightArt.TEAL);
        }
        // Steps.
        int sy = y + h - 18, each = (w - 8) / STEPS.length;
        c.fill(x + 2, sy - 3, x + w - 2, y + h - 2, 0x30000000);
        for (int i = 0; i < STEPS.length; i++) {
            int sx = x + 4 + i * each;
            boolean on = i == step;
            c.fill(sx, sy - 3, sx + each - 2, sy - 2, on ? Draw.EMBER : Draw.FRAME);
            c.text("guide.relicforge.ui.breach.step." + STEPS[i], sx + 2, sy + 2, on ? Draw.WHITE : Draw.MUTED);
        }
    }
}
