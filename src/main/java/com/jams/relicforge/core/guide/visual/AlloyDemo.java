package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Alloying (rf490): a clutch of four iron and two copper in the Hearth (the most units is the base metal, three or
 * more), the Bellows Furnace melting each in its own band, iron's then copper's, and the piece that comes out made of
 * both. Which mixes take a name of their own is not shown: those pages are found by making them.
 */
public final class AlloyDemo extends Anim {
    private static final int CYCLE = 160;
    private static final int IRON = 0xFFD8D8D8, COPPER = 0xFFE07A4A;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), p = cycle(partial, CYCLE);
        // The clutch.
        int cx = x + 8;
        c.text("guide.relicforge.ui.alloy.clutch", cx, y + 6, Draw.EMBER);
        for (int i = 0; i < 6; i++) {
            int sx = cx + (i % 3) * 20, sy = y + 22 + (i / 3) * 20;
            Draw.slot(c, sx, sy);
            c.icon(Icon.of(i < 4 ? "minecraft:iron_ingot" : "minecraft:copper_ingot")
                    .note(i < 4 ? "guide.relicforge.ui.alloy.base" : "guide.relicforge.ui.alloy.minor"), sx + 1, sy + 1, 1);
        }
        c.text("guide.relicforge.ui.alloy.base_rule", cx, y + 66, Draw.TEXT);
        c.text("guide.relicforge.ui.alloy.max_rule", cx, y + 78, Draw.MUTED);
        c.tip(cx, y + 64, 70, 24, "guide.relicforge.ui.alloy.rules.tip");
        // The furnace: a band for each material, the lower-melting one first.
        int gx = x + 104, gy = y + 18, gh = h - 40;
        c.text("guide.relicforge.ui.alloy.melt", gx - 14, y + 6, Draw.EMBER);
        c.fill(gx, gy, gx + 14, gy + gh, Draw.STAGE);
        Draw.outline(c, gx - 1, gy - 1, 16, gh + 2, Draw.FRAME);
        int phase = p < 0.5f ? 0 : 1;
        float q = phase == 0 ? p / 0.5f : (p - 0.5f) / 0.5f;
        double from = phase == 0 ? 0.45 : 0.45, to = phase == 0 ? 0.45 : 0.75;
        double s = Math.min(1, q * 3);
        s = s * s * (3 - 2 * s);
        double centre = from + (to - from) * s + Math.sin(t * 0.09) * 0.04;
        int bandH = 14, by = gy + gh - (int) (centre * gh) - bandH / 2;
        int colour = phase == 0 ? IRON : COPPER;
        c.fill(gx + 1, by, gx + 13, by + bandH, Draw.alpha(colour, 0.55));
        double needle = centre + Math.sin(t * 0.21) * 0.035;
        int ny = gy + gh - (int) (needle * gh);
        c.fill(gx - 3, ny, gx + 17, ny + 1, Draw.WHITE);
        c.icon(Icon.of("minecraft:iron_ingot"), gx + 20, y + 22, phase == 0 ? 1f : 0.75f);
        c.icon(Icon.of("minecraft:copper_ingot"), gx + 20, y + 42, phase == 1 ? 1f : 0.75f);
        c.fill(gx + 18, (phase == 0 ? y + 22 : y + 42) + 2, gx + 19, (phase == 0 ? y + 22 : y + 42) + 14, Draw.EMBER);
        c.tip(gx - 2, gy, 40, gh, "guide.relicforge.ui.alloy.melt.tip");
        // The piece.
        int rx = x + 170;
        Draw.arrow(c, rx - 18, y + 50, 14, Draw.EMBER, t);
        c.text("guide.relicforge.ui.alloy.piece", rx, y + 6, Draw.EMBER);
        Draw.slot(c, rx + 16, y + 40);
        c.icon(Icon.artifact("blade", "iron", "common").note("guide.relicforge.ui.alloy.piece.tip"), rx + 17, y + 41, 1);
        Draw.centred(c, "guide.relicforge.ui.alloy.mix", rx + 26, y + 66, Draw.TEXT);
        Draw.centred(c, "guide.relicforge.ui.alloy.named", rx + 26, y + 80, Draw.WARN);
        c.tip(rx, y + 64, 60, 26, "guide.relicforge.ui.alloy.named.tip");
    }
}
