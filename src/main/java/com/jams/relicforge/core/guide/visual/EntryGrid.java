package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

import java.util.List;

/**
 * A field card of named things in columns (set pieces, calamities...): one at a time lights up, or the one under
 * the mouse, and the strip along the bottom says what it does. Each entry is a name key and a one-line hint key.
 */
public final class EntryGrid extends Anim {
    public record Entry(String name, String hint) {}

    private final String header;
    private final List<Entry> entries;
    private final int cols, colour;
    private static final int EACH = 60, ROW = 12;

    /** {@code header} is a lang key over the grid, or null for none. */
    public EntryGrid(String header, List<Entry> entries, int cols, int colour) {
        this.header = header;
        this.entries = List.copyOf(entries);
        this.cols = cols;
        this.colour = colour;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int top = y + 4;
        if (header != null) {
            c.text(header, x + 4, top, Draw.EMBER);
            top += 13;
        }
        int rows = (entries.size() + cols - 1) / cols, colW = (w - 8) / cols;
        int lit = (int) (t / EACH) % entries.size();
        for (int i = 0; i < entries.size(); i++) {
            int ex = x + 4 + (i / rows) * colW, ey = top + (i % rows) * ROW;
            if (c.hovering(ex - 2, ey - 2, colW - 2, ROW)) lit = i;
        }
        for (int i = 0; i < entries.size(); i++) {
            int ex = x + 4 + (i / rows) * colW, ey = top + (i % rows) * ROW;
            boolean on = i == lit;
            if (on) c.fill(ex - 2, ey - 2, ex + colW - 4, ey + ROW - 2, Draw.alpha(colour, 0.2));
            c.fill(ex, ey + 3, ex + 3, ey + 6, on ? Draw.WHITE : colour);
            String key = entries.get(i).name();
            int room = colW - 12, tw = c.width(key);
            if (tw > room) c.scaled(key, ex + 6, ey + 1, room / (float) tw, on ? Draw.WHITE : colour);
            else c.text(key, ex + 6, ey, on ? Draw.WHITE : colour);
            c.tip(ex - 2, ey - 2, colW - 2, ROW, entries.get(i).hint());
        }
        // The lit entry, spelled out along the bottom.
        int sy = top + rows * ROW + 3;
        if (y + h - sy >= 22) {
            c.fill(x + 2, sy, x + w - 2, y + h - 2, 0x30000000);
            c.fill(x + 2, sy, x + w - 2, sy + 1, Draw.alpha(colour, 0.5));
            float fade = Math.max(0.15f, Math.min(1, (t % EACH) / 8f));
            if (c.hovering(x, top, w, rows * ROW)) fade = 1;
            c.paragraph(entries.get(lit).hint(), x + 6, sy + 4, w - 12, Draw.alpha(Draw.TEXT, fade));
        }
    }
}
