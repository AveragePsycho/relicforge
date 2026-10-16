package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The Concord from above (Emblems step 5): the plinth with the blank framed on it, and round it the pillars, each as
 * tall as its relic's rank (Common 1 to Mythic 5) with the relic framed on top. The works' tier caps how many
 * pillars count; then the bind draws each relic in to the blank.
 */
public final class ConcordDemo extends Anim {
    /** The eight places a pillar can stand, two blocks out, clockwise from north. */
    private static final int[][] SPOTS = {{0, -2}, {2, -2}, {2, 0}, {2, 2}, {0, 2}, {-2, 2}, {-2, 0}, {-2, -2}};
    /** What stands where at each tier: a relic's rank (an index into {@link Draw#RANKS}) per used spot. */
    private static final int[][] LAYOUT = {{2, -1, 1, -1, 0, -1, -1, -1}, {2, -1, 3, -1, 1, -1, 0, -1}, {2, 4, 3, -1, 1, 0, 2, -1}};
    private static final int PERIOD = 120, CELL = 13;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int tier = (int) (t / PERIOD) % LAYOUT.length;
        float into = t % PERIOD;
        int ox = x + 62, oy = y + 58;
        // The ground grid.
        for (int gx = -2; gx <= 2; gx++) for (int gy = -2; gy <= 2; gy++) {
            int px = ox + gx * CELL - CELL / 2, py = oy + gy * CELL - CELL / 2;
            c.fill(px, py, px + CELL - 1, py + CELL - 1, 0xFF1C150F);
        }
        int frame = Draw.tier(tier);
        // The plinth and its blank.
        Draw.box(c, ox - CELL / 2, oy - CELL / 2, CELL - 1, CELL - 1, 0xFF3A2C1E, frame);
        boolean bound = into > 80;
        c.icon(Icon.of(bound ? "emblem" : "emblem_blank"), ox - 6, oy - 6, 0.75f);
        int used = 0;
        for (int i = 0; i < SPOTS.length; i++) {
            int rank = LAYOUT[tier][i];
            if (rank < 0) continue;
            used++;
            int px = ox + SPOTS[i][0] * CELL, py = oy + SPOTS[i][1] * CELL, height = rank + 1;
            Draw.box(c, px - CELL / 2, py - CELL / 2, CELL - 1, CELL - 1, Draw.lerp(0xFF2A2018, frame, 0.25 + 0.15 * height), frame);
            String hgt = Canvas.literal(String.valueOf(height));
            c.text(hgt, px + CELL / 2 - 1, py - CELL / 2 - 4, Draw.MUTED);
            // The relic rises off its pillar into the blank once the bind is made.
            float f = Math.max(0, Math.min(1, (into - 60) / 20f));
            if (f < 1) {
                int ix = Math.round(px - 6 + (ox - px) * f), iy = Math.round(py - 6 + (oy - py) * f);
                c.icon(Icon.relic(Draw.RANKS[rank]), ix, iy, 0.75f);
            }
            if (into > 50 && into < 80) Draw.line(c, px, py, ox, oy, Draw.alpha(0xFF000000 | Draw.rank(rank), 0.35), 1);
        }
        if (bound) Draw.ring(c, ox, oy, 9 + (into - 80) / 6f, Draw.alpha(Draw.EMBER, Math.max(0, 1 - (into - 80) / 40f)), 1);
        // The rules, beside it.
        int tx = x + 120;
        c.text("guide.relicforge.ui.emblem.tier", tx, y + 4, Draw.tier(tier), Draw.TIERS[tier].substring(0, 1).toUpperCase() + Draw.TIERS[tier].substring(1), used);
        c.text("guide.relicforge.ui.emblem.height", tx, y + 34, Draw.TEXT);
        for (int r = 0; r < Draw.RANKS.length; r++) {
            int rx = tx + r * 22;
            c.icon(Icon.relic(Draw.RANKS[r]), rx, y + 46, 0.75f);
            c.text(Canvas.literal(String.valueOf(r + 1)), rx + 4, y + 60, 0xFF000000 | Draw.rank(r));
        }
        c.text("guide.relicforge.ui.emblem.mana", tx, y + 78, Draw.MUTED);
        c.text(bound ? "guide.relicforge.ui.emblem.bound" : into > 50 ? "guide.relicforge.ui.emblem.binding" : "guide.relicforge.ui.emblem.ready",
                tx, y + 100, bound ? Draw.GOOD : Draw.TEXT);
    }
}
