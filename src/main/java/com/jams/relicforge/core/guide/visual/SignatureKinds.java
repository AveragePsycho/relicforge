package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.ui.StackCellArt;
import com.jams.relicforge.core.ui.StackEntry;

/**
 * The signatures that build no stacks (rf119), one card each: a brand's single mark (a cell with no
 * bar, its effect changing), a vow's held cell lighting and going dark as it's kept and broken, a bond
 * lighting up the relics it counts in a row of core slots, and a legacy's tally filling step by step.
 * Each card names an example underneath, swapping every few seconds.
 */
public final class SignatureKinds extends Anim {
    private static final String[] KINDS = {"brand", "vow", "bond", "legacy"};
    private static final String[] BRAND_ICONS = {"hobbled", "exposed", "sapped", "blighted"};
    private static final String[] VOW_ICONS = {"might", "aegis", "swiftness", "thrift"};
    private static final int[] SLOT_COLOURS = {0xFFE0524D, 0xFF5FD4E0, 0xFFE0524D, 0xFF9BE33A, 0xFFE0524D, 0xFFB76BFF};
    private static final int FIRE = 0xFFE0524D, ICE = 0xFF5FD4E0, EARTH = 0xFF9B7A4A;
    private static final int EACH = 60, EXAMPLES = 3;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cw = (w - 12) / 2, ch = (h - 12) / 2;
        for (int i = 0; i < 4; i++) {
            int cx = x + 4 + (i % 2) * (cw + 4), cy = y + 4 + (i / 2) * (ch + 4);
            c.fill(cx, cy, cx + cw, cy + ch, 0x18FFFFFF);
            c.fill(cx, cy, cx + cw, cy + 1, 0x40F2C14E);
            c.text("guide.relicforge.sig.kind." + KINDS[i], cx + 4, cy + 3, Draw.EMBER);
            int ax = cx + 4, ay = cy + 15;
            switch (i) {
                case 0 -> brand(c, ax, ay, t);
                case 1 -> vow(c, ax, ay, t);
                case 2 -> bond(c, ax, ay, cw - 8, t);
                default -> legacy(c, ax, ay, cw - 8, t);
            }
            int n = (int) (t / EACH + i) % EXAMPLES;
            float f = (t % EACH) / EACH;
            double a = f < 0.1 ? f / 0.1 : f > 0.9 ? (1 - f) / 0.1 : 1;
            c.text("guide.relicforge.sig.kind." + KINDS[i] + "." + n, cx + 4, cy + ch - 12, Draw.alpha(Draw.TEXT, a));
        }
    }

    /** One mark, no count: the cell has no bar, only its timer's shade. */
    private static void brand(Canvas c, int x, int y, float t) {
        String icon = BRAND_ICONS[(int) (t / EACH) % BRAND_ICONS.length];
        double left = 1 - (t % 40) / 40.0;
        StackCellArt.draw(c::fill, x, y, new StackEntry(StackEntry.Kind.BRAND, 1, icon, "", ICE, 0, 0, 0, 100, false), left, false);
        c.text("guide.relicforge.sig.kind.brand.cell", x + StackCellArt.CELL + 4, y + 7, Draw.MUTED);
    }

    /** Kept: the cell lights; broken: it goes dark until kept again. */
    private static void vow(Canvas c, int x, int y, float t) {
        boolean held = (t % 80) < 52;
        String icon = VOW_ICONS[(int) (t / 80) % VOW_ICONS.length];
        if (held) {
            StackCellArt.draw(c::fill, x, y, new StackEntry(StackEntry.Kind.VOW, 2, icon, "", FIRE, 0, 0, 0, 100, false), 1, false);
        } else {
            c.fill(x, y, x + StackCellArt.CELL, y + StackCellArt.CELL, 0xFF0B0B10);
            c.fill(x + 1, y + 1, x + StackCellArt.CELL - 1, y + StackCellArt.CELL - 1, 0xFF2A2430);
        }
        c.text(held ? "guide.relicforge.sig.kind.vow.held" : "guide.relicforge.sig.kind.vow.broken", x + StackCellArt.CELL + 4, y + 7,
                held ? Draw.GOOD : Draw.BAD);
    }

    /** A row of core slots; the fire relics a kindred bond counts light up one by one. */
    private static void bond(Canvas c, int x, int y, int w, float t) {
        int slot = Math.min(14, (w - 4) / SLOT_COLOURS.length - 2);
        int counted = (int) (t / 15) % 4, seen = 0;
        for (int i = 0; i < SLOT_COLOURS.length; i++) {
            int sx = x + i * (slot + 2);
            boolean self = i == 0, kin = !self && SLOT_COLOURS[i] == FIRE;
            boolean lit = self || (kin && seen++ < counted);
            c.fill(sx, y, sx + slot, y + slot, 0xFF0B0B10);
            c.fill(sx + 1, y + 1, sx + slot - 1, y + slot - 1, Draw.alpha(SLOT_COLOURS[i], lit ? 0.95 : 0.3));
            if (self) c.fill(sx, y - 2, sx + slot, y - 1, Draw.EMBER);
        }
        String gift = Canvas.literal("+" + Math.min(counted, 2) * 7 + "%");
        c.text(gift, x, y + slot + 3, Draw.GOOD);
    }

    /** The tally fills a bar in steps, each step a notch. */
    private static void legacy(Canvas c, int x, int y, int w, float t) {
        int steps = 8, done = (int) (t / 12) % (steps + 3);
        int bw = w - 4;
        c.fill(x, y + 4, x + bw, y + 10, 0xC0000000);
        for (int i = 0; i < steps; i++) {
            int a = x + bw * i / steps, b = x + bw * (i + 1) / steps - 1;
            c.fill(a, y + 4, b, y + 10, i < Math.min(done, steps) ? Draw.lerp(EARTH, Draw.EMBER, i / (double) steps) : 0x30FFFFFF);
        }
        String grown = Canvas.literal("+" + Math.min(done, steps) + "%");
        c.text(grown, x, y + 14, Draw.GOOD);
    }
}
