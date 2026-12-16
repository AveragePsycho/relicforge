package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.martial.MartialArt;

import java.util.Locale;

/**
 * Every martial art at a glance, in the colour of the lowest rank it can roll at, with a mark for how its key works
 * (hold to wind up, or hold to keep it going). Hovering one gives its one-line hint.
 */
public final class MartialList extends Anim {
    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        MartialArt[] arts = java.util.Arrays.stream(MartialArt.values()).filter(a -> !a.bloom()).toArray(MartialArt[]::new);   // the Bloom's come out of its cities
        MartialArt picked = null;
        int cols = 3, rows = (arts.length + cols - 1) / cols, rowH = 13;
        // Columns sized to their longest names.
        int[] colX = {2, 86, 168};
        int top = y + 4;
        for (int i = 0; i < arts.length; i++) {
            MartialArt a = arts[i];
            int col0 = i / rows, colW = (col0 + 1 < cols ? colX[col0 + 1] : w - 2) - colX[col0];
            int cx = x + colX[col0], cy = top + (i % rows) * rowH;
            int col = Draw.rank(a.minRarity.ordinal());
            boolean over = c.hovering(cx, cy - 1, colW - 4, rowH);
            if (over) picked = a;
            if (over) c.fill(cx - 2, cy - 2, cx + colW - 4, cy + rowH - 2, Draw.alpha(col, 0.18));
            c.fill(cx, cy + 3, cx + 3, cy + 6, col);
            int tw = c.text("relicforge.delivery." + a.id, cx + 6, cy, over ? Draw.TEXT : col);
            if (a.mode != MartialArt.Mode.INSTANT) {
                String mark = "guide.relicforge.ui.martial.mark." + a.mode.name().toLowerCase(Locale.ROOT);
                c.text(mark, Math.min(cx + 8 + tw, cx + colW - 4 - c.width(mark)), cy, Draw.EMBER);
            }
            c.tip(cx, cy - 1, colW - 4, rowH, "tooltip.relicforge.delivery_hint." + a.id);
        }
        int ly = top + rows * rowH + 6;
        if (ly + 10 <= y + h) {
            int lx = x + 4;
            lx += c.text("guide.relicforge.ui.martial.mark.charged", lx, ly, Draw.EMBER) + 3;
            lx += c.text("guide.relicforge.ui.martial.charged", lx, ly, Draw.MUTED) + 10;
            lx += c.text("guide.relicforge.ui.martial.mark.channel", lx, ly, Draw.EMBER) + 3;
            c.text("guide.relicforge.ui.martial.channel", lx, ly, Draw.MUTED);
        }
        // Guide pass 2026-10-27 (Q4 A, the rack): the hovered art, or each in turn, with the weapons it favours.
        if (picked == null) picked = arts[(ticks / 50) % arts.length];
        int py = ly + 13;
        if (py + 20 > y + h) return;
        c.fill(x + 2, py - 2, x + w - 2, y + h - 2, 0x40000000);
        int px = x + 6;
        px += c.text("relicforge.delivery." + picked.id, px, py, Draw.rank(picked.minRarity.ordinal())) + 6;
        if (picked.affinity.isEmpty()) c.text("guide.relicforge.ui.martial.any_weapon", px, py, Draw.MUTED);
        else {
            px += c.text("guide.relicforge.ui.martial.favours", px, py, Draw.MUTED,
                    Math.round(com.jams.relicforge.core.martial.MartialRules.AFFINITY_BONUS * 100)) + 4;
            for (com.jams.relicforge.core.martial.WeaponClass wc : picked.affinity) {
                String key = "guide.relicforge.ui.weapon." + wc.name().toLowerCase(Locale.ROOT);
                if (px + c.width(key) > x + w - 6) break;
                px += c.text(key, px, py, Draw.TEXT) + 5;
            }
        }
        if (picked.cooldown > 0) c.text("guide.relicforge.ui.martial.numbers", x + 6, py + 11, Draw.MUTED,
                trim(picked.weapon), trim(picked.relic), trim(picked.cooldown / 20.0));
        else c.text("guide.relicforge.ui.martial.numbers_free", x + 6, py + 11, Draw.MUTED, trim(picked.weapon), trim(picked.relic));
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "");
    }
}
