package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The heat bar over the hotbar, as the game shows it while you hold the workpiece: it cools (eight
 * times fast here), flashes for its last ten seconds, goes cold, and the furnace heats it again.
 * The tongs sit in the off-hand slot.
 */
public final class HeatHudDemo extends Anim {
    /** Two minutes of cooling shown in fifteen seconds, then the reheat. */
    private static final int COOL = 300, REHEAT = 40, ROUND = COOL + 60 + REHEAT;
    private static final double WORKABLE = 0.3;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float r = time(partial) % ROUND;
        double heat;
        if (r < COOL) heat = 1 - (1 - 0.12) * r / COOL;
        else if (r < COOL + 60) heat = 0.12;
        else heat = 0.12 + 0.88 * (r - COOL - 60) / REHEAT;
        // Seconds of work left: the game's 2:00 run, scaled to the demo.
        double over = Math.max(0, heat - WORKABLE) / (1 - WORKABLE);
        int left = (int) Math.ceil(over * 120 * 0.82);
        // The hotbar, with the workpiece held and the tongs in the other hand.
        int hx = x + w / 2 - 91 + 14, hy = y + h - 24;
        c.fill(hx, hy, hx + 182, hy + 22, 0xFF3A3A3A);
        for (int i = 0; i < 9; i++) {
            c.fill(hx + 1 + i * 20, hy + 1, hx + 21 + i * 20, hy + 21, 0xFF8B8B8B);
            c.fill(hx + 2 + i * 20, hy + 2, hx + 20 + i * 20, hy + 20, 0xFF5A5A5A);
        }
        c.icon(Icon.workpiece(heat), hx + 3, hy + 3, 1);
        c.icon(Icon.of("minecraft:iron_pickaxe"), hx + 23, hy + 3, 1);
        c.icon(Icon.of("minecraft:bread", 12), hx + 43, hy + 3, 1);
        Draw.outline(c, hx - 1, hy - 1, 24, 24, Draw.WHITE);
        int ox = hx - 29;
        c.fill(ox, hy, ox + 22, hy + 22, 0xFF3A3A3A);
        c.fill(ox + 2, hy + 2, ox + 20, hy + 20, 0xFF5A5A5A);
        c.icon(Icon.of("forge_tongs").note("guide.relicforge.ui.tongs_offhand"), ox + 3, hy + 3, 1);
        c.text("guide.relicforge.ui.offhand", ox - 4, hy - 11, Draw.MUTED);
        // The heat bar.
        int bw = 120, bx = x + w / 2 - bw / 2 + 14, by = hy - 26;
        c.fill(bx - 1, by - 1, bx + bw + 1, by + 5, 0xC0000000);
        boolean urgent = left > 0 && left <= 10 && (ticks / 4) % 2 == 0;
        c.fill(bx, by, bx + (int) Math.round(bw * heat), by + 4, urgent ? Draw.WHITE : Draw.heat(heat));
        int mark = bx + (int) Math.round(bw * WORKABLE);
        c.fill(mark, by - 2, mark + 1, by + 6, 0xFF6FA8E0);
        String text;
        int col;
        if (r >= COOL + 60) {
            text = "guide.relicforge.ui.reheating";
            col = Draw.EMBER;
        } else if (left > 0) {
            text = "guide.relicforge.ui.workable";
            col = left <= 10 ? 0xFFFF6A50 : 0xFFFFD08A;
        } else {
            text = "guide.relicforge.ui.cold";
            col = 0xFF8FC0F0;
        }
        Draw.centred(c, text, bx + bw / 2, by - 12, col, Draw.clock(left));
        // The furnace lights up for the reheat.
        boolean fire = r >= COOL + 60;
        int fx = x + 8, fy = y + 10;
        if (fire) Draw.disc(c, fx + 16, fy + 16, 16, Draw.alpha(Draw.EMBER, 0.3 + 0.2 * Math.sin(ticks * 0.6)));
        c.icon(Icon.block("bellows_furnace", ""), fx, fy, 2);
        c.text("guide.relicforge.ui.below_30", fx + 38, fy + 4, Draw.MUTED);
        c.text("guide.relicforge.ui.reheat_here", fx + 38, fy + 15, fire ? Draw.EMBER : Draw.MUTED);
    }
}
