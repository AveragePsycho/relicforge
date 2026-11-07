package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * rf754 (forging rework polish): a blade's fitting slots and where each fitting is made, lighting one at a time.
 */
public final class FittingsDemo extends Anim {
    private static final String[] SLOTS = {"guard", "grip", "pommel", "gem", "inlay"};
    private static final String[] MADE = {"block.relicforge.lathe", "block.relicforge.lathe", "block.relicforge.lathe", "guide.relicforge.ui.made.jeweller", "guide.relicforge.ui.made.wire"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int lit = (int) (time(partial) / 30) % SLOTS.length;
        // The blade, point to the right: pommel, grip, guard, then the blade with its inlay and gem.
        int by = y + 40;
        c.fill(x + 14, by - 4, x + 22, by + 5, lit == 2 ? Draw.BRASS_LIGHT : 0xFF8A8A92);
        c.fill(x + 22, by - 2, x + 50, by + 3, lit == 1 ? Draw.BRASS_LIGHT : 0xFF6A4A2E);
        c.fill(x + 50, by - 12, x + 56, by + 13, lit == 0 ? Draw.BRASS_LIGHT : 0xFF8A8A92);
        c.fill(x + 56, by - 4, x + 196, by + 5, 0xFFC8CDD6);
        c.fill(x + 196, by - 2, x + 206, by + 3, 0xFFC8CDD6);
        c.fill(x + 70, by, x + 150, by + 1, lit == 4 ? Draw.BRASS_LIGHT : 0xFF6A6E78);
        Draw.disc(c, x + 53, by, 3, lit == 3 ? Draw.BRASS_LIGHT : 0xFF6A9CE0);
        // Where it's made.
        String slot = "fitting.relicforge.slot." + SLOTS[lit];
        Draw.centred(c, slot, x + w / 2, y + 70, Draw.BRASS_LIGHT);
        Draw.centred(c, MADE[lit], x + w / 2, y + 84, Draw.MUTED);
        Draw.centred(c, "block.relicforge.fitters_bench", x + w / 2, y + 104, Draw.TEXT);
        Draw.arrowDown(c, x + w / 2, y + 94, 8, Draw.MUTED);
    }
}
