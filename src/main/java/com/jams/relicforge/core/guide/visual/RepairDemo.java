package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.AnvilArt;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * A worn pickaxe at the Forge Anvil: an iron ingot is drawn from the pack, the hammer falls, and the
 * durability jumps by the tier's share (25, 34 or 50%), with no levels spent. Cycles the tiers.
 */
public final class RepairDemo extends Anim {
    private static final int ROUND = 90;
    private static final double[] SHARE = {0.25, 0.34, 0.5};
    private final AnvilArt art = new AnvilArt();

    @Override
    public void tick() {
        super.tick();
        art.tick();
        if (ticks % ROUND == 40) art.strike(0.8f);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int tier = (int) (t / ROUND) % 3;
        float into = t % ROUND;
        double before = 0.2;
        double dur = into < 40 ? before : before + SHARE[tier] * Math.min(1, (into - 40) / 8.0);
        // The pickaxe, big, with its durability bar.
        int px = x + 20, py = y + 20;
        Draw.socket(c, px, py, 48, Draw.FRAME);
        c.icon(Icon.of("minecraft:iron_pickaxe").detail("damage:" + (1 - dur)), px + 8, py + 8, 2);
        int bw = 48, by = py + 54;
        c.fill(px, by, px + bw, by + 4, 0xFF000000);
        c.fill(px, by, px + (int) (bw * dur), by + 3, Draw.lerp(0xFFFF4040, 0xFF40FF40, dur));
        Draw.centred(c, "=" + Math.round(dur * 100) + "%", px + bw / 2, by + 7, Draw.TEXT);
        // The ingot flies from the pack to the anvil.
        int ax = x + 104, ay = y + 54;
        art.draw(c, ax, ay, 2, t, into < 40 ? -1 : Draw.heat(0.6) & 0xFFFFFF, true);
        if (into > 10 && into < 40) {
            float f = (into - 10) / 30f;
            int ix = (int) (x + 200 + (ax + 20 - x - 200) * f), iy = (int) (y + 92 + (ay - 18 - y - 92) * f - Math.sin(f * Math.PI) * 20);
            c.icon(Icon.of("minecraft:iron_ingot"), ix, iy, 1);
        }
        c.icon(Icon.of("minecraft:iron_ingot", 8), x + 200, y + 92, 1);
        c.text("guide.relicforge.ui.pack", x + 196, y + 110, Draw.MUTED);
        // The tier and its share.
        Draw.centred(c, "workshop.relicforge.tier." + Draw.TIERS[tier], x + 214, y + 12, Draw.tier(tier));
        Draw.centred(c, "=+" + Math.round(SHARE[tier] * 100) + "%", x + 214, y + 24, into >= 40 ? Draw.GOOD : 0xFF5B4A7A);
        if (into >= 48) Draw.pill(c, "guide.relicforge.ui.no_levels", ax + 26, y + h - 14, Draw.GOOD);
    }
}
