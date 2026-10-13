package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Materials that start above Common, each row lighting in turn: diamond, Facsimile eyes and the
 * Mutant's parts start Uncommon; netherite starts Rare. Underneath, a Perfect forging's extra rank (up to Rare, rf325).
 */
public final class RankFloors extends Anim {
    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int lit = (int) (t / 40) % 3;
        row(c, x, y + 8, w, lit == 0, 1, Icon.of("minecraft:diamond"), Icon.of("facsimile_eye"), Icon.of("mutant_heart"), Icon.of("mutant_carapace"));
        row(c, x, y + 38, w, lit == 1, 2, Icon.of("minecraft:netherite_ingot"));
        // Perfect: one rank up.
        int py = y + 76;
        boolean on = lit == 2;
        c.fill(x + 6, py - 4, x + w - 6, py + 38, on ? 0x30F2C14E : 0x18FFFFFF);
        c.text("artifact.relicforge.quality.perfect", x + 14, py + 8, Draw.STAMINA);
        c.text("guide.relicforge.ui.plus_rank", x + 14, py + 18, Draw.rank(2));
        Draw.rankChip(c, 1, x + 120, py + 10);
        Draw.arrow(c, x + 146, py + 14, 30, on ? Draw.EMBER : Draw.FRAME, t);
        Draw.rankChip(c, 2, x + 206, py + 10);
        if (on) Draw.sparkle(c, x + 230, py + 4, 3, Draw.rank(2));
        Draw.centred(c, "guide.relicforge.ui.if_tier_allows", x + w / 2 + 30, py + 26, Draw.MUTED);
    }

    private static void row(Canvas c, int x, int y, int w, boolean on, int rank, Icon... icons) {
        c.fill(x + 6, y - 4, x + w - 6, y + 22, on ? 0x30F2C14E : 0x18FFFFFF);
        for (int i = 0; i < icons.length; i++) c.icon(icons[i], x + 12 + i * 20, y, 1);
        Draw.arrow(c, x + 100, y + 8, 30, on ? Draw.EMBER : Draw.FRAME, 0);
        c.text("guide.relicforge.ui.at_least", x + 140, y + 4, Draw.MUTED);
        Draw.rankChip(c, rank, x + 140 + c.width("guide.relicforge.ui.at_least") + 30, y + 4);
    }
}
