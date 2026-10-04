package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Real Facsimiles turning on a plinth, a new body rolled every few seconds, three at once so the
 * differences show. Where the game can't draw one, a flat stand-in from the same seed.
 */
public final class CreatureShowcase extends Anim {
    private static final int EACH = 100;
    private final String kind;

    public CreatureShowcase(String kind) {
        this.kind = kind;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int roll = (int) (t / EACH);
        float into = t % EACH;
        int n = kind.equals("sunken") ? 1 : 3;
        for (int i = 0; i < n; i++) {
            int cx = x + w * (2 * i + 1) / (2 * n), base = y + h - 16;
            long seed = 0xFAC5L * 31 + roll * 7L + i * 1013L;
            c.fill(cx - 26, base, cx + 26, base + 4, 0xFF3A3150);
            c.fill(cx - 22, base + 4, cx + 22, base + 7, 0xFF2A2433);
            float yaw = 200 + t * 2.5f + i * 120;
            int size = kind.equals("sunken") ? 70 : 54;
            Draw.disc(c, cx, base - size / 2, 24, 0x18FFFFFF);
            if (!c.creature(kind, seed, cx, base, size, yaw)) {
                if (kind.equals("sunken")) Silhouette.fish(c, cx, base - 30, 120, 0xFF5A6A78, t, seed);
                else Silhouette.facsimile(c, seed, cx, base, size, kind.equals("winged"), t);
            }
            if (into < 6) Draw.disc(c, cx, base - size / 2, 20 * (1 - into / 6f) + 4, Draw.alpha(Draw.WHITE, 0.5 * (1 - into / 6f)));
        }
        c.text("guide.relicforge.ui.no_two", x + 4, y + 4, Draw.MUTED);
    }
}
