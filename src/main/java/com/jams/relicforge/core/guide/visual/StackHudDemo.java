package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.ui.StackCellArt;
import com.jams.relicforge.core.ui.StackEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * The stack display (rf71), as the HUD draws it. A creature takes a frost affliction and a doom, and
 * their cells fill over its head; then the crosshair settles on it and the row opens into a list with
 * names and counts. Meanwhile your own blessing fills above the relic panel and pulses when ready.
 */
public final class StackHudDemo extends Anim {
    private static final int ROUND = 220, ICE = 0x7FD8FF, VOID = 0x8A4DFF, EARTH = 0x9C7A4A;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        float r = t % ROUND;
        int ground = y + h - 34;
        c.fill(x + 4, ground, x + w - 4, ground + 1, Draw.FRAME);

        // The creature, and what's stacking on it.
        int cx = x + w - 70;
        c.fill(cx - 7, ground - 30, cx + 7, ground - 12, 0xFF6A5A70);
        c.fill(cx - 5, ground - 38, cx + 5, ground - 30, 0xFF8A7A90);
        c.fill(cx - 3, ground - 35, cx - 1, ground - 33, Draw.BAD);
        c.fill(cx + 1, ground - 35, cx + 3, ground - 33, Draw.BAD);
        c.fill(cx - 6, ground - 12, cx - 2, ground, 0xFF5A4A60);
        c.fill(cx + 2, ground - 12, cx + 6, ground, 0xFF5A4A60);
        List<StackEntry> on = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int frost = Math.min(6, (int) (r / 14) + 1);
        on.add(new StackEntry(StackEntry.Kind.MARK, 1, "slow", "Creeping Frost", ICE, frost, 6, 0, 100, false));
        names.add("Creeping Frost");
        if (r > 40) {
            on.add(new StackEntry(StackEntry.Kind.MARK, 2, "doom", "Tolling Gloom", VOID, Math.min(5, (int) ((r - 40) / 22) + 1), 8, 0, 100, false));
            names.add("Tolling Gloom");
        }
        double left = 1 - (r % 14) / 40.0;
        boolean aimed = r > 120;
        if (!aimed) {
            int rowW = on.size() * (StackCellArt.CELL + 2) - 2;
            int rx = cx - rowW / 2, ry = ground - 44 - StackCellArt.CELL;
            for (int i = 0; i < on.size(); i++) cell(c, rx + i * (StackCellArt.CELL + 2), ry, on.get(i), left, false);
        } else {
            int lineH = StackCellArt.CELL + 1, textW = 0;
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < on.size(); i++) {
                StackEntry e = on.get(i);
                String label = Canvas.literal(names.get(i) + "  " + e.stacks() + "/" + e.max());
                labels.add(label);
                textW = Math.max(textW, c.width(label));
            }
            int lw = StackCellArt.CELL + 4 + textW, lh = on.size() * lineH - 1;
            int lx = Math.min(x + w - lw - 6, cx - lw / 2), ly = ground - 41 - lh;
            c.fill(lx - 3, ly - 3, lx + lw + 3, ly + lh + 3, 0xA0000000);
            c.fill(lx - 3, ly - 3, lx + lw + 3, ly - 2, 0x60FFFFFF);
            for (int i = 0; i < on.size(); i++) {
                int ly2 = ly + i * lineH;
                cell(c, lx, ly2, on.get(i), left, false);
                c.text(labels.get(i), lx + StackCellArt.CELL + 4, ly2 + 6, 0xFFFFD0E0);
            }
            // The crosshair on it.
            c.fill(cx - 4, ground - 25, cx + 5, ground - 24, Draw.WHITE);
            c.fill(cx, ground - 29, cx + 1, ground - 20, Draw.WHITE);
            Draw.pill(c, "guide.relicforge.ui.stacks.look", x + w - 70, ground + 10, Draw.TEXT);
        }

        // Your own row above the relic panel: a ward blessing filling, then pulsing ready.
        int px = x + 10, py = ground + 6;
        c.fill(px, py, px + 70, py + 12, 0xC0202028);
        c.text("guide.relicforge.ui.stacks.panel", px + 4, py + 2, Draw.MUTED);
        int ward = Math.min(6, (int) (r / 20) + 1);
        boolean ready = ward == 6;
        StackEntry mine = new StackEntry(StackEntry.Kind.BLESSING, 3, "ward", "Stone's Mantle", EARTH, ward, 6, 0, 100, ready);
        int my = py - 4 - StackCellArt.CELL;
        cell(c, px, my, mine, 1 - (r % 20) / 60.0, ready && (ticks / 5) % 2 == 0);
        c.text("guide.relicforge.ui.stacks.yours", px + StackCellArt.CELL + 4, my + 6, Draw.EMBER);
    }

    private static void cell(Canvas c, int x, int y, StackEntry e, double left, boolean pulse) {
        StackCellArt.draw(c::fill, x, y, e, left, pulse);
        String count = Canvas.literal(Integer.toString(e.stacks()));
        c.text(count, StackCellArt.countX(x) - c.width(count), y + StackCellArt.COUNT_Y,
                e.ready() ? StackCellArt.COUNT_READY : StackCellArt.COUNT);
    }
}
