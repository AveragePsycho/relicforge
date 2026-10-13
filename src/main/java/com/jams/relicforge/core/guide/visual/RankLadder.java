package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The five ranks as steps climbing to the right, each with its relic; the first three show the
 * shard that drops at that rank, the top two the hammer: forged only. A glow climbs the stairs.
 */
public final class RankLadder extends Anim {
    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int n = 5, sw = 46, x0 = x + (w - n * sw) / 2 + 1, base = y + h - 20;
        int lit = (int) (t / 24) % (n + 2);
        for (int i = 0; i < n; i++) {
            int sx = x0 + i * sw, top = base - 16 - i * 13, col = Draw.rank(i);
            boolean on = i == lit;
            c.fill(sx + 2, top, sx + sw - 2, base, Draw.lerp(Draw.PAPER, col, on ? 0.35 : 0.12));
            c.fill(sx + 2, top, sx + sw - 2, top + 2, col);
            Draw.rankChip(c, i, sx + sw / 2, base + 5);
            int bob = on ? (int) Math.round(-2 - Math.sin(t * 0.4) * 1.5) : 0;
            c.icon(Icon.relic(Draw.RANKS[i]), sx + sw / 2 - 8, top - 20 + bob, 1);
            if (on) Draw.sparkle(c, sx + sw / 2 + 9, top - 20 + bob, 2, col);
            // Below the step: where it comes from.
            if (i < 3) {
                c.icon(Icon.shard(Draw.RANKS[i], 1).note("guide.relicforge.ui.drops"), sx + sw / 2 - 6, top + 4, 0.75f);
            } else {
                c.icon(Icon.of("forge_anvil").note("guide.relicforge.ui.forged_only"), sx + sw / 2 - 6, top + 4, 0.75f);
            }
        }
        c.text("guide.relicforge.ui.drops", x + 4, y + 4, Draw.MUTED);
        int fw = c.width("guide.relicforge.ui.forged_only");
        c.text("guide.relicforge.ui.forged_only", x + w - 4 - fw, y + 4, Draw.EMBER);
    }
}
