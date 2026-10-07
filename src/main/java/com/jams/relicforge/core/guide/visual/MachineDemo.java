package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Machine arrays: a carved chest ferries its wheat in tumbling arcs to a chest across the way, and a carved
 * block's latch flips a lamp on and off each time it's struck.
 */
public final class MachineDemo extends Anim {
    private static final int FLIGHT = 22, GAP = 12, LATCH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int ground = y + h - 12;
        c.fill(x, ground, x + w, ground + 2, 0xFF4A4038);
        // Ferry: chest to chest.
        int ax = x + 8, bxx = x + 110, cs = 28, cy = ground - cs;
        chest(c, ax, cy, cs);
        chest(c, bxx, cy, cs);
        for (int g = 0; g < 5; g++) c.fill(ax + cs - 2, cy + 4 + g * 5, ax + cs, cy + 6 + g * 5, 0xFF2C2A28);
        float ph = (t % (FLIGHT + GAP));
        if (ph < FLIGHT) {
            float f = ph / FLIGHT;
            int ix = (int) (ax + cs + (bxx - ax - cs - 10) * f), iy = (int) (cy + 2 - Math.sin(f * Math.PI) * 44);
            c.icon(Icon.of("minecraft:wheat"), ix, iy, 0.8f);
        }
        Draw.pill(c, "rune.relicforge.name.ferry", (ax + bxx + cs) / 2, y + 14, Draw.EMBER);
        // Latch: a carved block, a lamp beside it.
        int lx = x + 168, bs = 30, by = ground - bs;
        boolean on = ((int) (t / LATCH)) % 2 == 1;
        float since = t % LATCH;
        int off = since < 6 ? (int) Math.round(Math.sin(since / 6 * Math.PI) * 3) : 0;
        c.fill(lx - off, by, lx + bs - off, by + bs, 0xFF7A7672);
        Draw.outline(c, lx - off, by, bs, bs, 0xFF4E4A46);
        for (int g = 0; g < 4; g++) c.fill(lx + 4 + g * 6 - off, by + bs - 3, lx + 6 + g * 6 - off, by + bs, on ? 0xFFE0524D : 0xFF2C2A28);
        int lampX = lx + bs + 4;
        c.fill(lampX, by, lampX + bs, by + bs, on ? 0xFFF2C14E : 0xFF5A4630);
        Draw.outline(c, lampX, by, bs, bs, on ? 0xFFFFE8A0 : 0xFF3A2C1E);
        if (on) Draw.sparkle(c, lampX + bs / 2, by + bs / 2, 5, Draw.WHITE);
        if (since < 8) Draw.mouse(c, lx - 14, by - 10, true);
        Draw.pill(c, "rune.relicforge.name.latch", lx + bs + 3, y + 14, on ? Draw.WARN : Draw.MUTED);
    }

    private static void chest(Canvas c, int x, int y, int s) {
        c.fill(x, y, x + s, y + s, 0xFF8A5A2C);
        c.fill(x, y + s / 3, x + s, y + s / 3 + 1, 0xFF4A2E16);
        c.fill(x + s / 2 - 1, y + s / 3 - 2, x + s / 2 + 2, y + s / 3 + 3, 0xFFB0B0B0);
        Draw.outline(c, x, y, s, s, 0xFF4A2E16);
    }
}
