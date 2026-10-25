package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rank.RankRules;

/**
 * Unleashing a Mythic relic's calamity, as a timeline: the Unleash key lights, the pool loses its share, the
 * calamity runs (a different one each loop), then every core slot burns out and the relic rests.
 */
public final class UnleashDemo extends Anim {
    private static final String[] SHOWN = {"world_stop", "starfall", "singularity", "blight", "behemoth"};
    private static final int PERIOD = 180, PRESS = 14, RUN = 30, BURN = 100, SLOTS = 6;
    private static final int MYTHIC = Draw.rank(4);

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), p = t % PERIOD;
        int loop = (int) (t / PERIOD);
        // The relic and its key.
        int rx = x + 10, ry = y + 10;
        c.fill(rx - 2, ry - 2, rx + 34, ry + 34, Draw.alpha(MYTHIC, p >= RUN && p < BURN ? 0.35 + 0.15 * Math.sin(t * 0.4) : 0.12));
        c.icon(Icon.relic("mythic"), rx, ry, 2);
        Draw.key(c, "guide.relicforge.ui.key.unleash", rx + 9, ry + 40, p >= PRESS && p < PRESS + 6);
        c.text("guide.relicforge.ui.unleash.key", rx - 4, ry + 58, Draw.MUTED);
        // The pool loses its share on the press.
        int bx = x + 64, by = y + 12, bw = w - 72;
        double cost = RankRules.CALAMITY_COST, drop = p < PRESS ? 0 : Math.min(1, (p - PRESS) / 8.0);
        double pool = 0.9 - cost * drop + (p > BURN ? Math.min(cost, (p - BURN) / 300.0) : 0);
        c.text("guide.relicforge.ui.unleash.pool", bx, by, Draw.MANA);
        Draw.bar(c, bx, by + 11, bw, 6, pool, Draw.MANA);
        if (drop > 0 && p < RUN + 20) {
            int a = bx + (int) (bw * (0.9 - cost)), b = bx + (int) (bw * 0.9);
            c.fill(a, by + 11, b, by + 17, Draw.alpha(Draw.WHITE, 0.6 * (1 - Math.max(0, (p - RUN) / 20.0))));
            c.text("guide.relicforge.ui.unleash.cost", a, by + 20, Draw.WARN, Math.round(cost * 100) + "%");
        }
        // The calamity runs.
        int cy = y + 52;
        if (p >= RUN - 6 && p < BURN) {
            String id = SHOWN[loop % SHOWN.length];
            float k = Math.min(1, (p - RUN + 6) / 6f);
            Draw.pill(c, "calamity.relicforge." + id, bx + bw / 2, cy, Draw.alpha(MYTHIC, Math.max(0.15, k)));
            int pulse = (int) ((p - RUN) * 2) % 40;
            if (p >= RUN) Draw.ring(c, bx + bw / 2, cy + 4, 10 + pulse, Draw.alpha(MYTHIC, 0.5 * (1 - pulse / 40.0)), 1);
        }
        // Then every slot in the core burns out, and the relic rests.
        int sy = y + 78, size = 14, gap = 4, sx = bx;
        boolean burnt = p >= BURN - 10 && p < PERIOD - 8;
        c.text(burnt ? "guide.relicforge.ui.unleash.burnout" : "guide.relicforge.ui.unleash.core", sx, sy - 12, burnt ? Draw.BAD : Draw.MUTED);
        for (int i = 0; i < SLOTS; i++) {
            int ax = sx + i * (size + gap);
            boolean self = i == 2;
            int col = self ? MYTHIC : 0xFF5FD4E0;
            c.fill(ax - 1, sy - 1, ax + size + 1, sy + size + 1, self ? MYTHIC : Draw.FRAME);
            c.fill(ax, sy, ax + size, sy + size, burnt ? 0xFF2A2430 : Draw.alpha(col, 0.55));
            if (burnt) {
                c.fill(ax + 3, sy + 4, ax + 7, sy + 5, Draw.EMBER);
                c.fill(ax + 6, sy + 5, ax + 8, sy + 9, Draw.EMBER);
                c.fill(ax + 8, sy + 9, ax + 11, sy + 10, Draw.EMBER);
            }
        }
        if (p >= BURN) {
            int left = (int) Math.ceil(RankRules.CALAMITY_REST * (1 - (p - BURN) / (PERIOD - BURN)));
            c.text("guide.relicforge.ui.unleash.rest", sx, sy + size + 6, Draw.MUTED, String.valueOf(Math.max(1, left)));
        }
    }
}
