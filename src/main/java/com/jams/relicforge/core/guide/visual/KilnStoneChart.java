package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.workshop.KilnStone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Kiln stones (Jams 2026-11-07, K5 A): every stone family a kiln's walls can be built of, a block of each in a grid
 * (the writ stone chart's blocks): hover one (else each in turn) for its name and what it does to a kiln. Lang keys
 * {@code workshop.relicforge.kilnstone.<id>} and {@code .does}, shared with the Smith's Square's kiln card.
 */
public final class KilnStoneChart extends Anim {
    private static final int PER_TURN = 40, PER = 6, CELL = 18;

    /** The families shown: plain stone first, then each family with a quirk once (red nether bricks are nether bricks...). */
    public static List<WritStone> families() {
        List<WritStone> out = new ArrayList<>();
        out.add(WritStone.PLAIN);
        for (WritStone s : WritStone.values()) {
            if (s != KilnStone.shown(s) || !KilnStone.quirky(s) || out.contains(s)) continue;
            out.add(s);
        }
        return out;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        List<WritStone> all = families();
        int gx = x + 2, gy = y + 2;
        int shown = (int) (time(partial) / PER_TURN) % all.size();
        for (int i = 0; i < all.size(); i++) {
            int sx = gx + (i % PER) * CELL, sy = gy + (i / PER) * CELL;
            if (c.hovering(sx, sy, CELL, CELL)) shown = i;
        }
        for (int i = 0; i < all.size(); i++) {
            int sx = gx + (i % PER) * CELL, sy = gy + (i / PER) * CELL;
            Draw.box(c, sx, sy, CELL - 1, CELL - 1, i == shown ? Draw.INSET : Draw.STAGE, i == shown ? Draw.BRASS_LIGHT : Draw.EDGE);
            c.iconQuiet(Icon.of("minecraft:" + StoneChart.BLOCKS[all.get(i).ordinal()]), sx, sy, 1);
        }
        String id = all.get(shown).name().toLowerCase(Locale.ROOT);
        int px = gx + PER * CELL + 6, pw = x + w - px - 2;
        c.text("workshop.relicforge.kilnstone." + id, px, y + 2, 0xFFF2C14E);
        String does = all.get(shown) == WritStone.PLAIN ? "guide.relicforge.kilnstone.plain" : "workshop.relicforge.kilnstone." + id + ".does";
        c.paragraph(does, px, y + 13, pw, Draw.MUTED);
    }
}
