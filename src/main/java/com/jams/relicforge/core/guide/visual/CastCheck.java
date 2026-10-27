package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.StatRules;

/**
 * "Can I cast it?" (guide pass 2026-10-27, Q4 A): a slider of points put into Intellect, the Mana pool they give, and
 * each rank's cast cost against it, from the live tables (StatRules, CastProfile). A rank the pool covers lights up with
 * how many casts a full pool holds. Hover along the slider to set it; left alone it sweeps. Might fills Stamina the same way.
 */
public final class CastCheck extends Anim {
    /** Points the slider runs to. */
    static final int MAX_POINTS = 40;
    private static final int SWEEP = 320;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int tx = x + 64, tw = w - 76, ty = y + 18;
        // The slider: hovered, it follows the mouse; otherwise it sweeps up and back.
        double s = (t % SWEEP) / SWEEP, f = s < 0.5 ? s * 2 : 2 - s * 2;
        int points = (int) Math.round(f * MAX_POINTS);
        for (int p = 0; p <= MAX_POINTS; p++) {
            int px = tx + tw * p / MAX_POINTS;
            if (c.hovering(px - 2, ty - 6, 4 + tw / MAX_POINTS, 16)) points = p;
        }
        c.text("attribute.name.relicforge.intellect", x + 6, ty - 3, Draw.MANA);
        c.fill(tx, ty, tx + tw, ty + 3, Draw.TRACK);
        int knob = tx + tw * points / MAX_POINTS;
        c.fill(tx, ty, knob, ty + 3, Draw.alpha(Draw.MANA, 0.8));
        c.fill(knob - 1, ty - 4, knob + 2, ty + 7, Draw.WHITE);
        c.tip(tx - 2, ty - 6, tw + 4, 16, "guide.relicforge.ui.cast_check.slider.tip");
        double pool = StatRules.BASE_MAX_MANA + points * StatRules.POOL_PER_POINT;
        int level = 1 + (points + Assimilation.POINTS_PER_LEVEL - 1) / Assimilation.POINTS_PER_LEVEL;
        c.text("guide.relicforge.ui.cast_check.points", x + 6, ty + 9, Draw.MUTED, points, level);
        c.text("guide.relicforge.ui.cast_check.pool", tx + tw - c.width("guide.relicforge.ui.cast_check.pool", (int) pool), ty + 9, Draw.TEXT, (int) pool);

        // Each rank: its cost as a bar against the pool's line.
        double top = CastProfile.baseCost(4) * 3;
        int bx = x + 64, bw = w - 116, row = 14, ry0 = y + 44;
        int poolX = bx + (int) Math.min(bw, bw * pool / top);
        for (int r = 0; r < 5; r++) {
            int ry = ry0 + r * row;
            double cost = CastProfile.baseCost(r);
            boolean can = pool >= cost;
            int col = Draw.rank(r);
            c.text("rarity.relicforge." + Draw.RANKS[r], x + 6, ry, can ? col : Draw.alpha(col, 0.45));
            c.fill(bx, ry + 2, bx + bw, ry + 7, Draw.TRACK);
            int cw = (int) Math.max(2, bw * cost / top);
            c.fill(bx, ry + 2, bx + cw, ry + 7, can ? Draw.alpha(col, 0.85) : Draw.alpha(Draw.BAD, 0.5));
            int casts = (int) Math.floor(pool / cost);
            if (can) c.text("guide.relicforge.ui.cast_check.casts", bx + bw + 6, ry, Draw.TEXT, casts);
            else Draw.cross(c, bx + bw + 8, ry + 1, Draw.alpha(Draw.BAD, 0.8));
            c.tip(x + 4, ry - 1, w - 8, row, "guide.relicforge.ui.cast_check.rank.tip", (int) cost);
        }
        c.fill(poolX, ry0 - 3, poolX + 1, ry0 + 5 * row - 2, Draw.MANA);
        String might = "guide.relicforge.ui.cast_check.might";
        c.scaled(might, x + 6, y + h - 11, Math.min(1, (w - 12) / (float) c.width(might)), Draw.MUTED);
    }
}
