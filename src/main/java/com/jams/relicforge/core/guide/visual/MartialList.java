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
        MartialArt[] arts = MartialArt.values();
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
    }
}
