package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * Drops laid out like a loot table, in labelled rows. One item at a time is picked out, with its
 * name and what it makes written under the grid; hovering any item says the same.
 * Each item's note is {@code guide.relicforge.drop.<item path>}.
 */
public final class DropGrid extends Anim {
    /** A labelled row of items. */
    public record Row(String label, List<String> items) {}

    private static final int EACH = 40;
    private final List<Row> rows;

    public DropGrid(List<Row> rows) {
        this.rows = List.copyOf(rows);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int total = 0;
        for (Row r : rows) total += r.items().size();
        int pick = (int) (t / EACH) % total, k = 0;
        String picked = "";
        for (int ri = 0; ri < rows.size(); ri++) {
            Row r = rows.get(ri);
            int ry = y + 4 + ri * 34;
            c.text(r.label(), x + 4, ry, Draw.MUTED);
            for (int i = 0; i < r.items().size(); i++, k++) {
                int sx = x + 4 + i * 21, sy = ry + 11;
                boolean on = k == pick;
                Draw.socket(c, sx, sy, 18, on ? Draw.EMBER : Draw.FRAME);
                String id = r.items().get(i);
                Icon icon = Icon.of(id);
                c.icon(icon.note("guide.relicforge.drop." + icon.path()), sx + 1, sy + 1 - (on ? 1 : 0), 1);
                if (on) picked = id;
            }
        }
        if (!picked.isEmpty()) {
            Icon icon = Icon.of(picked);
            int by = y + h - 22;
            c.fill(x + 2, by - 3, x + w - 2, by + 20, 0x30F2C14E);
            c.text("guide.relicforge.drop." + icon.path() + ".name", x + 6, by, Draw.EMBER);
            c.text("guide.relicforge.drop." + icon.path(), x + 6, by + 10, Draw.TEXT);
        }
    }
}
