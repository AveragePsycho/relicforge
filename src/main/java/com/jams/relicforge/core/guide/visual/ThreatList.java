package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Visual;

import java.util.List;

/**
 * A field card of what to watch for: each part and what it does to you, a row at a time lighting up.
 * The rows are lang keys {@code guide.relicforge.threat.<id>} (the part) and {@code .<id>.does}.
 */
public final class ThreatList extends Anim {
    private final List<String> threats;
    private final Visual below;

    public ThreatList(List<String> threats) {
        this(threats, null);
    }

    /** With a little demonstration in the room left under the rows. */
    public ThreatList(List<String> threats, Visual below) {
        this.threats = List.copyOf(threats);
        this.below = below;
    }

    @Override
    public void tick() {
        super.tick();
        if (below != null) below.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int row = Math.min(15, (h - 4) / threats.size());
        int lit = (int) (t / 30) % threats.size();
        for (int i = 0; i < threats.size(); i++) {
            int ry = y + 3 + i * row;
            boolean on = i == lit;
            if (on) c.fill(x + 2, ry - 2, x + w - 2, ry + row - 3, 0x30F2C14E);
            c.fill(x + 6, ry + 2, x + 10, ry + 6, on ? Draw.EMBER : 0xFF5B4A7A);
            String id = threats.get(i);
            int pw = c.text("guide.relicforge.threat." + id, x + 14, ry, 0xFFF2C14E);
            c.text("guide.relicforge.threat." + id + ".does", Math.max(x + 92, x + 14 + pw + 6), ry, on ? Draw.TEXT : Draw.MUTED);
        }
        int used = 3 + threats.size() * row + 2;
        if (below != null && h - used > 24) below.draw(c, x + 2, y + used, w - 4, h - used - 2, partial);
    }
}
