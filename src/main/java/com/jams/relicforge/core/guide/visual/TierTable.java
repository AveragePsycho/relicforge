package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.workshop.WorkshopTier;

/**
 * Crude, Tempered and Resonant side by side: the block in each tier's look, the highest rank it
 * makes, and its timing window drawn to scale with a marker sweeping through it. Guide pass 2026-10-27 (Q4 A, the tier
 * ladder): read from {@link WorkshopTier}; hovering a tier lights it and gives what it costs and that Fabled and Mythic
 * work plays at its own narrower window whatever the tier.
 */
public final class TierTable extends Anim {
    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        WorkshopTier[] tiers = WorkshopTier.values();
        int cw = w / tiers.length, over = -1;
        for (int i = 0; i < tiers.length; i++) if (c.hovering(x + i * cw, y, cw, h)) over = i;
        for (int i = 0; i < tiers.length; i++) {
            WorkshopTier tier = tiers[i];
            int cx = x + i * cw + cw / 2;
            boolean lit = over < 0 || over == i;
            if (over == i) c.fill(x + i * cw + 2, y + 2, x + (i + 1) * cw - 2, y + h - 2, Draw.alpha(Draw.tier(i), 0.12));
            Draw.disc(c, cx, y + 40, 16, Draw.alpha(Draw.tier(i), lit ? 0.2 : 0.08));
            c.icon(Icon.block("forge_anvil", Draw.TIERS[i]), cx - 16, y + 12, 2);
            Draw.centred(c, "workshop.relicforge.tier." + Draw.TIERS[i], cx, y + 50, lit ? Draw.tier(i) : Draw.alpha(Draw.tier(i), 0.5));
            c.text("guide.relicforge.ui.up_to", cx - c.width("guide.relicforge.ui.up_to") / 2, y + 64, Draw.MUTED);
            Draw.rankChip(c, tier.maxRarity.ordinal(), cx, y + 76);
            // The window, to scale, with a sweeping marker.
            int bw = cw - 16, bx = cx - bw / 2, by = y + 98;
            c.fill(bx, by, bx + bw, by + 8, Draw.TRACK);
            int half = (int) Math.round(7 * tier.window);
            c.fill(cx - half, by, cx + half, by + 8, 0xA0B07A2E);
            c.fill(cx - half / 3, by, cx + half / 3, by + 8, 0xFFF2C14E);
            double s = (t * 0.06 + i * 0.7) % 2, p = s <= 1 ? s : 2 - s;
            int mx = bx + (int) (p * bw);
            c.fill(mx, by - 2, mx + 1, by + 10, Draw.WHITE);
            Draw.centred(c, "guide.relicforge.ui.window", cx, by + 12, Draw.MUTED, "×" + tier.window);
            c.tip(x + i * cw, y, cw, h, "guide.relicforge.ui.tier." + tier.id() + ".tip");
        }
    }
}
