package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Dying in the Annex (rf318): on the left a player falls and a Death Cache settles where they lay, its three days
 * running; on the right what happens to each thing: the Spatial Core keeps its relics, your own gear goes in the cache,
 * and all haul is lost.
 */
public final class AnnexDeath extends Anim {
    private static final int PERIOD = 160;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, 104, h - 4);
        float t = time(partial), p = (t % PERIOD) / PERIOD;
        int ground = y + h - 26, sx = x + 50;
        BlightArt.ground(c, x + 2, x + 104, ground, y + h - 4);
        if (p < 0.3f) Draw.player(c, sx, ground, 24);
        else if (p < 0.4f) c.fill(sx - 10, ground - 4, sx + 10, ground, 0xFF3FA9B5);
        else {
            int drop = (int) Math.max(0, (0.5f - p) * 200);
            c.icon(Icon.of("annex_cache"), sx - 8, ground - 16 - drop, 1);
            int hours = Math.max(0, 72 - (int) ((p - 0.5f) * 2 * 72));
            c.text("guide.relicforge.ui.annex.cache_left", x + 6, y + 6, Draw.WARN, hours / 24, hours % 24);
        }
        c.tip(sx - 10, ground - 18, 20, 18, "guide.relicforge.ui.annex.cache.tip");
        int rx = x + 112;
        c.fill(rx - 4, y + 4, rx - 3, y + h - 4, Draw.FRAME);
        row(c, rx, y + 6, Icon.relic("fabled"), "guide.relicforge.ui.annex.kept", Draw.GOOD, p > 0.35f);
        row(c, rx, y + 44, Icon.of("annex_cache"), "guide.relicforge.ui.annex.cached", Draw.WARN, p > 0.45f);
        row(c, rx, y + 82, Icon.of("lattice_ingot"), "guide.relicforge.ui.annex.lost", Draw.BAD, p > 0.35f);
        if (p > 0.35f) Draw.line(c, rx + 1, y + 90, rx + 17, y + 98, Draw.BAD, 2);
    }

    private static void row(Canvas c, int x, int y, Icon icon, String key, int colour, boolean lit) {
        c.icon(icon, x, y + 2, 1);
        c.text(key, x + 22, y, lit ? colour : Draw.MUTED);
        c.text(key + ".sub", x + 22, y + 10, lit ? Draw.TEXT : Draw.MUTED);
        c.text(key + ".sub2", x + 22, y + 20, lit ? Draw.TEXT : Draw.MUTED);
        c.tip(x, y, 130, 30, key + ".tip");
    }
}
