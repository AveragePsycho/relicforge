package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Assemblies step 7: the Smith's Guide pages for Assemblies, each written into the book the first time the reader does
 * the thing it shows (hidden advancements under workshop/assembly). Drawn flat in the bench's iron and brass.
 */
public final class AssemblyPages {
    private AssemblyPages() {}

    private static final int IRON = 0xFF8C9098, IRON_DARK = 0xFF5A5E66, WOOD = 0xFF6A4A2E, GLOW = 0xFF9FE6F0;

    /** A part's block on the page, lit while it is the one being seated. */
    private static void part(Canvas c, int x0, int y0, int x1, int y1, int colour, boolean lit) {
        c.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, lit ? Draw.BRASS_LIGHT : 0xFF1A140E);
        c.fill(x0, y0, x1, y1, colour);
        c.fill(x0, y1 - 1, x1, y1, Draw.alpha(0xFF000000, 0.35));
    }

    /** Parts seat on a frame one by one; runes on a part act on it and on everything further out, never back. */
    public static final class Tree extends Anim {
        private static final String[] SLOTS = {"chamber", "barrel", "muzzle"};

        @Override
        public void draw(Canvas c, int x, int y, int w, int h, float partial) {
            int step = (int) (time(partial) / 40) % 5;
            int by = y + 34;
            // the frame: receiver, grip, stock
            part(c, x + 40, by - 6, x + 92, by + 8, IRON_DARK, false);
            part(c, x + 52, by + 8, x + 62, by + 26, WOOD, false);
            part(c, x + 10, by - 4, x + 40, by + 6, WOOD, false);
            if (step >= 1) part(c, x + 92, by - 5, x + 104, by + 7, IRON, step == 1);
            if (step >= 2) part(c, x + 104, by - 3, x + 170, by + 3, IRON, step == 2);
            if (step >= 3) part(c, x + 170, by - 5, x + 184, by + 5, IRON, step == 3);
            // a rune cut on the chamber glows, and its light runs outward along the tree
            if (step >= 4) {
                float t = cycle(partial, 40);
                int reach = x + 98 + (int) (t * 86);
                c.fill(x + 96, by - 1, Math.min(reach, x + 184), by + 1, GLOW);
                Draw.disc(c, x + 98, by + 1, 2, GLOW);
                Draw.centred(c, "guide.relicforge.ui.assembly.outward", x + w / 2, y + 70, Draw.TEXT);
            } else if (step >= 1) {
                Draw.centred(c, "assembly.relicforge.kind." + SLOTS[step - 1], x + w / 2, y + 70, Draw.BRASS_LIGHT);
            } else Draw.centred(c, "guide.relicforge.ui.assembly.frame", x + w / 2, y + 70, Draw.MUTED);
            Draw.centred(c, "block.relicforge.fitters_bench", x + w / 2, y + 92, Draw.MUTED);
        }
    }

    /** A Lockwork piece's controls: left mouse fires, right aims, R reloads, Shift and R switch the fire mode. */
    public static final class Lockwork extends Anim {
        @Override
        public void draw(Canvas c, int x, int y, int w, int h, float partial) {
            int phase = (int) (time(partial) / 30) % 4;
            int by = y + 26;
            float heat = Math.min(1, (time(partial) % 120) / 90f);
            part(c, x + 30, by - 6, x + 80, by + 7, IRON_DARK, false);
            part(c, x + 6, by - 4, x + 30, by + 6, WOOD, false);
            part(c, x + 46, by + 7, x + 55, by + 22, WOOD, false);
            part(c, x + 54, by + 7, x + 64, by + 18, IRON, phase == 2);
            part(c, x + 80, by - 3, x + 150, by + 3, Draw.lerp(IRON, 0xFFFF5A1E, phase == 0 ? heat * 0.7 : 0), false);
            if (phase == 0 && (ticks / 4) % 3 == 0) {
                Draw.disc(c, x + 154, by, 4, 0xFFFFD27A);
                c.fill(x + 158, by - 1, x + w - 8, by, Draw.alpha(0xFFFFE8B0, 0.7));
            }
            int ky = y + 60;
            String[] what = {"guide.relicforge.ui.assembly.fire", "guide.relicforge.ui.assembly.aim", "guide.relicforge.ui.assembly.reload",
                    "guide.relicforge.ui.assembly.select"};
            int kx = x + 12;
            switch (phase) {
                case 0 -> Draw.mouse(c, kx, ky, true);
                case 1 -> {
                    Draw.mouse(c, kx, ky, false);
                    c.fill(kx + 6, ky + 1, kx + 11, ky + 7, 0xFFFFE08A);
                }
                case 2 -> Draw.key(c, "=R", kx, ky, true);
                default -> {
                    int kw = Draw.key(c, "=Shift", kx, ky, true);
                    Draw.key(c, "=R", kx + kw + 3, ky, true);
                }
            }
            c.text(what[phase], x + 52, ky + 4, Draw.TEXT);
            if (phase == 0) Draw.centred(c, "guide.relicforge.ui.assembly.heat", x + w / 2, y + 90, Draw.MUTED);
        }
    }

    /** A Bellows piece's fuels: each tank sprays as itself. */
    public static final class Bellows extends Anim {
        private static final String[] FUELS = {"lava", "water", "molten", "brew"};
        private static final int[] COLOURS = {0xFFFF8A2A, 0xFF4A8AE8, 0xFFE8B040, 0xFFB070E0};

        @Override
        public void draw(Canvas c, int x, int y, int w, int h, float partial) {
            int f = (int) (time(partial) / 50) % FUELS.length;
            int by = y + 30;
            part(c, x + 14, by - 14, x + 38, by + 2, COLOURS[f], false); // the tank
            part(c, x + 38, by - 4, x + 88, by + 4, IRON_DARK, false);
            part(c, x + 52, by + 4, x + 61, by + 18, WOOD, false);
            part(c, x + 88, by - 6, x + 100, by + 6, IRON, false); // the nozzle
            // the stream, widening as it goes
            for (int i = 0; i < 18; i++) {
                float t = ((time(partial) * 0.06f) + i / 18f) % 1;
                int px = x + 102 + (int) (t * 96);
                int spread = (int) (t * 16);
                int py = by + (int) (Math.sin(i * 2.4 + ticks * 0.3) * spread);
                c.fill(px, py - 1, px + 3, py + 2, Draw.alpha(COLOURS[f], 1 - t * 0.6));
            }
            Draw.centred(c, "guide.relicforge.ui.assembly.fuel." + FUELS[f], x + w / 2, y + 64, Draw.BRASS_LIGHT);
            Draw.centred(c, "guide.relicforge.ui.assembly.fuel." + FUELS[f] + ".does", x + w / 2, y + 78, Draw.TEXT);
            Draw.centred(c, "guide.relicforge.ui.assembly.refill", x + w / 2, y + 96, Draw.MUTED);
        }
    }

    /** The four drives a forged weapon can carry. */
    public static final class Drive extends Anim {
        private static final String[] DRIVES = {"chain", "piston", "flywheel", "arc_coil"};

        @Override
        public void draw(Canvas c, int x, int y, int w, int h, float partial) {
            int d = (int) (time(partial) / 60) % DRIVES.length;
            float t = cycle(partial, 60);
            int by = y + 34;
            // the blade, its drive housing at the guard
            part(c, x + 14, by - 3, x + 46, by + 3, WOOD, false);
            part(c, x + 46, by - 9, x + 60, by + 9, IRON_DARK, true);
            int tip = x + 186;
            c.fill(x + 60, by - 4, tip, by + 4, 0xFFC8CDD6);
            switch (d) {
                case 0 -> { // teeth run along the edge
                    for (int i = 0; i < 16; i++) {
                        int px = x + 62 + (int) (((i / 16f) + t * 3) % 1 * (tip - x - 64));
                        c.fill(px, by - 6, px + 3, by - 4, IRON_DARK);
                        c.fill(px, by + 4, px + 3, by + 6, IRON_DARK);
                    }
                }
                case 1 -> { // charge, then the strike
                    int pull = t < 0.7f ? (int) (t / 0.7f * 10) : 0;
                    c.fill(x + 38 - pull, by - 6, x + 46, by + 6, IRON);
                    if (t >= 0.7f) Draw.ring(c, tip + 6, by, 4 + (t - 0.7f) * 50, Draw.alpha(Draw.BRASS_LIGHT, 1 - (t - 0.7f) / 0.3f), 2);
                }
                case 2 -> { // four hits, the fourth lands heavy
                    int hit = (int) (t * 4);
                    for (int i = 0; i < 4; i++) Draw.disc(c, x + 80 + i * 22, by + 22, 4, i < hit ? (i == 3 ? Draw.BRASS_LIGHT : Draw.MUTED) : Draw.INSET);
                    Draw.ring(c, x + 53, by, 6, Draw.BRASS_LIGHT, 1);
                    c.fill(x + 53, by - 1, x + 53 + (int) (Math.cos(t * 40) * 6), by + 1, Draw.BRASS_LIGHT);
                }
                default -> { // a hit jumps to a second foe
                    Draw.disc(c, tip + 6, by, 4, Draw.BAD);
                    Draw.disc(c, tip - 30, by + 26, 4, Draw.BAD);
                    if ((ticks / 3) % 2 == 0) Draw.line(c, tip + 6, by, tip - 30, by + 26, GLOW, 1);
                }
            }
            Draw.centred(c, "assembly.relicforge.variant.drive." + DRIVES[d], x + w / 2, y + 66, Draw.BRASS_LIGHT);
            Draw.centred(c, "guide.relicforge.ui.assembly.drive." + DRIVES[d], x + w / 2, y + 80, Draw.TEXT);
        }
    }

    /** An Enchant Seat: a book's enchantment lifted into it; Bolt raises it past the cap, and past it every block costs a charge. */
    public static final class Seat extends Anim {
        @Override
        public void draw(Canvas c, int x, int y, int w, int h, float partial) {
            float t = cycle(partial, 160);
            int cx = x + w / 2, by = y + 30;
            // the book gives up its enchantment to the seat
            c.fill(x + 20, by - 10, x + 40, by + 12, 0xFF6A2A6A);
            c.fill(x + 22, by - 8, x + 38, by + 10, 0xFF8A4A8A);
            Draw.arrow(c, x + 46, by, 24, Draw.MUTED, time(partial));
            part(c, x + 76, by - 8, x + 96, by + 8, IRON_DARK, t < 0.25f);
            Draw.disc(c, x + 86, by, 4, t < 0.25f ? Draw.MUTED : GLOW);
            // the level: the book's, the cap, and Bolt past it
            int gx = x + 110, gw = 90, cells = 5, cell = gw / cells;
            int level = t < 0.25f ? 0 : t < 0.5f ? 3 : 4;
            for (int i = 0; i < cells; i++) {
                int col = i < level ? (i >= 3 ? Draw.EMBER : Draw.BRASS_LIGHT) : Draw.INSET;
                c.fill(gx + i * cell, by - 4, gx + (i + 1) * cell - 2, by + 4, col);
            }
            c.fill(gx + 3 * cell - 1, by - 8, gx + 3 * cell, by + 8, Draw.BAD); // the cap
            // past the cap the reservoir drains a charge a block
            if (t >= 0.5f) {
                double charge = Math.max(0, 1 - (t - 0.5f) * 2.4);
                Draw.bar(c, gx, by + 14, gw, 4, charge, GLOW);
                c.text("guide.relicforge.ui.assembly.charge", gx, by + 22, Draw.MUTED);
            }
            Draw.centred(c, t < 0.5f ? "guide.relicforge.ui.assembly.seat.lift" : "guide.relicforge.ui.assembly.seat.past", cx, y + 80, Draw.TEXT);
        }
    }
}
