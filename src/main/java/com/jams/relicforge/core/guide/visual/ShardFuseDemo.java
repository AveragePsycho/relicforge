package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Ten shards fused anywhere: holding use with ten of one rank in the pack, a ring fills, the shards
 * spiral in and a relic of that rank forms.
 */
public final class ShardFuseDemo extends Anim {
    private static final int ROUND = 110, HOLD = 50;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), r = t % ROUND;
        String rank = Draw.RANKS[(int) (t / ROUND) % 3];
        int cx = x + w / 2, cy = y + 54;
        float f = Math.min(1, r / HOLD);
        boolean formed = r >= HOLD;
        // The ring filling while use is held.
        Draw.ring(c, cx, cy, 28, 0xFF3A3150, 3);
        int steps = (int) (f * 60);
        for (int i = 0; i < steps; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 60;
            int px = cx + (int) Math.round(Math.cos(a) * 28), py = cy + (int) Math.round(Math.sin(a) * 28);
            c.fill(px - 1, py - 1, px + 2, py + 2, Draw.rank(rank));
        }
        if (!formed) {
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI * 2 / 10 + t * 0.05 * (1 + f * 3);
                double rad = 44 - 30 * f * f;
                c.icon(Icon.shard(rank, 1), cx - 6 + (int) (Math.cos(a) * rad), cy - 6 + (int) (Math.sin(a) * rad * 0.8), 0.75f);
            }
        } else {
            float pop = Math.min(1, (r - HOLD) / 6f);
            Draw.disc(c, cx, cy, 16 + 4 * (1 - pop), Draw.alpha(Draw.rank(rank), 0.3));
            c.icon(Icon.relic(rank), cx - 16, cy - 16, 2);
            if (pop < 1) for (int k = 0; k < 6; k++) Draw.sparkle(c, cx + (int) (Math.cos(k) * 26), cy + (int) (Math.sin(k) * 26), 2, Draw.WHITE);
            Draw.rankChip(c, java.util.Arrays.asList(Draw.RANKS).indexOf(rank), cx, cy + 36);
        }
        // Hold right click.
        boolean down = !formed;
        c.fill(x + 10, y + 44, x + 22, y + 61, 0xFF5B4A7A);
        c.fill(x + 11, y + 45, x + 21, y + 60, 0xFF3A3150);
        c.fill(x + 16, y + 45, x + 21, y + 51, down ? 0xFFFFE08A : 0xFF4A3F60);
        c.text("guide.relicforge.ui.hold_use", x + 6, y + 66, down ? Draw.TEXT : Draw.MUTED);
        c.icon(Icon.shard(rank, 10), x + w - 46, y + 46, 1);
        Draw.centred(c, "guide.relicforge.ui.in_pack", x + w - 38, y + 66, Draw.MUTED);
    }
}
