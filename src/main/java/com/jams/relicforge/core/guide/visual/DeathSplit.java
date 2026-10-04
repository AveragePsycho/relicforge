package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * What a death takes and what it leaves you: two columns, what stays with you (relics bound in the
 * core, its trinkets, your stats and level) and what drops (the rest of the inventory, unbound relics),
 * with shards' five-minute clock running down.
 */
public final class DeathSplit extends Anim {
    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int half = w / 2;
        c.fill(x + 2, y + 2, x + half - 3, y + h - 2, 0x2055FF77);
        c.fill(x + half + 3, y + 2, x + w - 2, y + h - 2, 0x20E0524D);
        Draw.centred(c, "guide.relicforge.ui.stays", x + half / 2, y + 6, Draw.GOOD);
        Draw.centred(c, "guide.relicforge.ui.drops_on_death", x + half + half / 2, y + 6, Draw.BAD);
        item(c, x + 8, y + 22, Icon.relic("fabled"), "guide.relicforge.ui.bound_relics");
        item(c, x + 8, y + 44, Icon.artifact("ring", "gold", "rare"), "guide.relicforge.ui.trinkets");
        item(c, x + 8, y + 66, Icon.of("minecraft:experience_bottle"), "guide.relicforge.ui.stats_level");
        int dx = x + half + 9;
        float fall = (t % 80) / 80f;
        int dy = (int) (fall < 0.3 ? fall / 0.3 * 4 : 4);
        item(c, dx, y + 22 + dy, Icon.of("minecraft:chest"), "guide.relicforge.ui.inventory");
        item(c, dx, y + 44 + dy, Icon.relic("uncommon"), "guide.relicforge.ui.unbound");
        // Shards: a clock running down from 5:00.
        int left = 300 - (int) (t / 2) % 301;
        item(c, dx, y + 66, Icon.shard("rare", 1), "guide.relicforge.ui.shards_despawn");
        c.text("=" + Draw.clock(left), dx + 22, y + 78, left < 60 ? Draw.BAD : Draw.WARN);
        Draw.centred(c, "guide.relicforge.ui.conjured_gone", x + w / 2, y + h - 14, Draw.MUTED);
    }

    private static void item(Canvas c, int x, int y, Icon icon, String key) {
        c.icon(icon, x, y, 1);
        c.text(key, x + 20, y + 4, Draw.TEXT);
    }
}
