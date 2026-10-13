package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Attention (rf320), drawn like the Annex HUD's ring: it fills from blue to red and never falls, faster with noise,
 * and each quarter brings a stage (Noticed, Hunted, Purge, Collapse), listed on the right as it's reached.
 */
public final class AttentionRing extends Anim {
    private static final int PERIOD = 320;
    private static final String[] STAGES = {"noticed", "hunted", "purge", "collapse"};
    private static final String[] NOISE = {"kill", "works", "blast"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        double a = Math.min(100, (t % PERIOD) / (PERIOD - 30) * 100);
        int cx = x + 50, cy = y + 52, r = 30;
        Draw.ring(c, cx, cy, r, Draw.FRAME, 5);
        int steps = 120;
        for (int i = 0; i < steps * a / 100; i++) {
            double ang = -Math.PI / 2 + Math.PI * 2 * i / steps;
            int col = Draw.lerp(0xFF4A8CFF, 0xFFE0524D, i / (double) steps);
            int px = (int) Math.round(cx + Math.cos(ang) * r), py = (int) Math.round(cy + Math.sin(ang) * r);
            c.fill(px - 2, py - 2, px + 3, py + 3, col);
        }
        for (int s = 1; s <= 4; s++) {
            double ang = -Math.PI / 2 + Math.PI * 2 * s / 4;
            int px = (int) Math.round(cx + Math.cos(ang) * (r + 6)), py = (int) Math.round(cy + Math.sin(ang) * (r + 6));
            c.fill(px - 1, py - 1, px + 2, py + 2, a >= s * 25 ? Draw.WHITE : Draw.MUTED);
        }
        Draw.centred(c, "=" + (int) a, cx, cy - 4, Draw.lerp(0xFF8FB8FF, 0xFFFF8A80, a / 100));
        c.tip(cx - r, cy - r, 2 * r, 2 * r, "guide.relicforge.ui.attention.ring");
        // Noise: a puff rises off the ring now and then.
        int k = (int) (t / 30) % NOISE.length;
        float rise = (t % 30) / 30f;
        if (a < 100) c.text("guide.relicforge.ui.attention.noise." + NOISE[k], cx - 34, (int) (y + h - 14 - rise * 8),
                Draw.alpha(Draw.WARN, 1 - rise));
        // The stages.
        int rx = x + 104;
        for (int s = 0; s < STAGES.length; s++) {
            int ry = y + 6 + s * 29;
            boolean on = a >= (s + 1) * 25;
            if (on && (a < (s + 2) * 25 || s == 3)) c.fill(rx - 3, ry - 3, x + w - 2, ry + 25, Draw.alpha(Draw.BAD, 0.14));
            c.text("=" + (s + 1) * 25, rx, ry, on ? Draw.WARN : Draw.MUTED);
            c.text("annex.relicforge.stage." + STAGES[s], rx + 22, ry, on ? Draw.WHITE : Draw.MUTED);
            c.text("guide.relicforge.ui.attention." + STAGES[s], rx + 22, ry + 11, on ? Draw.TEXT : Draw.MUTED);
            c.tip(rx - 3, ry - 3, x + w - rx, 28, "guide.relicforge.ui.attention." + STAGES[s] + ".tip");
        }
    }
}
