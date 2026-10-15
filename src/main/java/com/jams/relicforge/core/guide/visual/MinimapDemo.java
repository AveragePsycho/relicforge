package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.nav.MapMotif;
import com.jams.relicforge.core.nav.MinimapRules;
import com.jams.relicforge.core.nav.Sense;

/**
 * The Minimap relic (rf386). Left, the map as it sits in the corner of the screen: land drifting under you as you
 * walk, your arrow in the middle, your waymark's flag, and what its motifs add (monsters, ore, chests, a spawner and
 * its ring, your trail, chunk lines, home on the rim). Right, the sixteen motifs; one lights up in turn and its marks
 * pulse on the map, and hovering one says what it adds.
 */
public final class MinimapDemo extends Anim {
    private static final int MAP = 100, CELL = 4, STEP = 40;
    private static final MapMotif[] MOTIFS = MapMotif.values();

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        MapMotif lit = MOTIFS[(int) (t / STEP) % MOTIFS.length];
        boolean pulse = (int) (t / 5) % 2 == 0;
        int mx = x + 8, my = y + 12;
        Draw.centred(c, "relicforge.boon.minimap", mx + MAP / 2, y + 1, Draw.EMBER);

        // The frame and the land drifting north-east under you.
        Draw.box(c, mx - 4, my - 4, MAP + 8, MAP + 8, 0xFF241A12, 0xFFB08A48);
        c.clip(mx, my, MAP, MAP);
        double drift = t * 0.06;
        for (int cy = 0; cy < MAP / CELL; cy++) {
            for (int cx = 0; cx < MAP / CELL; cx++) {
                int colour = land(cx + drift, cy - drift * 0.5, lit == MapMotif.CONTOURS);
                c.fill(mx + cx * CELL, my + cy * CELL, mx + cx * CELL + CELL, my + cy * CELL + CELL, colour);
                if (lit == MapMotif.SHADOWS && MinimapRules.hatch(cx, cy) && dark(cx + drift, cy - drift * 0.5)) {
                    c.fill(mx + cx * CELL, my + cy * CELL, mx + cx * CELL + CELL, my + cy * CELL + CELL, 0xA0C0281E);
                }
            }
        }
        // Chunk lines.
        int off = (int) ((drift * CELL) % 16);
        for (int i = -1; i < MAP / 16 + 2; i++) {
            int lx = mx + i * 16 - off, ly = my + i * 16 + (int) ((drift * 0.5 * CELL) % 16);
            int a = lit == MapMotif.CHARTS && pulse ? 0x90 : 0x30;
            if (lx >= mx && lx < mx + MAP) c.fill(lx, my, lx + 1, my + MAP, (a << 24) | 0xF2E3B8);
            if (ly >= my && ly < my + MAP) c.fill(mx, ly, mx + MAP, ly + 1, (a << 24) | 0xF2E3B8);
        }
        int ox = mx + MAP / 2, oy = my + MAP / 2;
        // Footsteps behind you.
        for (int i = 1; i < 14; i++) {
            int a = (int) (0xD0 * (1 - i / 16.0));
            int fx = ox - i * 3, fy = oy + i * 2 + (int) (Math.sin(i * 0.7) * 2);
            c.fill(fx, fy, fx + 1, fy + 1, (Math.min(255, a + (lit == MapMotif.FOOTSTEPS && pulse ? 0x30 : 0)) << 24) | 0xF4E6C0);
        }
        // A spawner and its ring.
        int sx = ox + 28, sy = oy + 22;
        Draw.dashedRing(c, sx, sy, 14, 14, lit == MapMotif.CAGES && pulse ? 0xC0FF5040 : 0x70D04040, t * 0.2f);
        Draw.box(c, sx - 2, sy - 2, 5, 5, 0xFF15110D, 0xFFB0B8C0);
        // Ore and chests.
        int[][] ores = {{-30, 18, Sense.oreColour("diamond_ore", 0)}, {-18, 30, Sense.oreColour("iron_ore", 0)},
                {-36, 6, Sense.oreColour("gold_ore", 0)}};
        for (int[] o : ores) gem(c, ox + o[0], oy + o[1], 0xFF000000 | o[2], lit == MapMotif.LODES && pulse);
        for (int[] b : new int[][] {{16, -26}, {20, -24}, {-24, -32}}) box(c, ox + b[0], oy + b[1], lit == MapMotif.HOARDS && pulse);
        // Creatures wandering: monsters red, animals pale, another player blue.
        for (int i = 0; i < 4; i++) {
            double a = t * 0.02 + i * 1.7;
            int px = ox + (int) (Math.cos(a) * (18 + i * 6)), py = oy + (int) (Math.sin(a * 1.3) * (14 + i * 5));
            pip(c, px, py, i < 2 ? 0xFFE04030 : 0xFFE6DCC4, (i < 2 ? lit == MapMotif.WATCH : lit == MapMotif.HERD) && pulse);
        }
        pip(c, ox - 10, oy - 38, 0xFF6EA8F0, lit == MapMotif.KIN && pulse);
        if (lit == MapMotif.WARNING) {
            for (int i = 0; i < 6; i++) c.fill(ox + 30 - i * 3, oy - 10 + i, ox + 31 - i * 3, oy - 9 + i, ((0xF0 - i * 0x24) << 24) | 0xFFB040);
            if (pulse) c.fill(mx + 1, oy + 20, mx + 4, oy + 31, 0xD0FF3020);
        }
        // The waymark flag, and home and your grave out on the rim.
        flag(c, ox + 22, oy - 14, 0xFFD83A2A);
        hearth(c, mx + MAP - 6, my + 12, lit == MapMotif.HEARTH && pulse);
        c.scaled("=212", mx + MAP - 18, my + 18, 0.5f, 0xFFF2E3B8);
        cross(c, mx + 6, my + MAP - 12, lit == MapMotif.FALLEN && pulse);
        c.scaled("=1.4k", mx + 9, my + MAP - 20, 0.5f, 0xFFF2E3B8);
        // You.
        Draw.disc(c, ox, oy, 3, 0xFF3A2410);
        Draw.disc(c, ox, oy, 2, 0xFFE8C77A);
        c.fill(ox, oy - 5, ox + 1, oy - 2, 0xFFE8C77A);
        // North on the rim: at the top, or round to the side when the map turns with you.
        if (lit == MapMotif.HELM) c.text("=N", mx + 2, oy - 4, pulse ? Draw.EMBER : 0xFFE8C77A);
        else c.text("=N", ox - 2, my + 1, 0xFFE8C77A);
        c.unclip();
        if (lit == MapMotif.BEARINGS) c.scaled("=-214  71  388  NE", mx, my + MAP + 5, 0.6f, Draw.TEXT);

        // The motifs, two columns; hover one for what it adds.
        int lx = x + 128, ly = y + 14;
        Draw.centred(c, "guide.relicforge.ui.minimap.motifs", lx + 58, y + 1, Draw.EMBER);
        for (int i = 0; i < MOTIFS.length; i++) {
            MapMotif m = MOTIFS[i];
            int col = i / 8, row = i % 8;
            int tx = lx + col * 62, ty = ly + row * 12;
            boolean on = m == lit;
            if (on) c.fill(tx - 2, ty - 2, tx + 58, ty + 9, 0x40E89A3C);
            c.scaled("relicforge.motif." + m.id, tx, ty, 0.75f, on ? Draw.EMBER : Draw.TEXT);
            c.tip(tx - 2, ty - 2, 60, 11, "explain.relicforge.motif." + m.id, args(m));
        }
        c.scaled("guide.relicforge.ui.minimap.hover", lx, y + h - 10, 0.75f, Draw.MUTED);
    }

    /** The explanation's numbers, as the explainer gives them. */
    private static Object[] args(MapMotif m) {
        return switch (m) {
            case LODES -> new Object[] {String.valueOf(Sense.ORE_REACH), String.valueOf(Sense.ORE_DEPTH)};
            case CAGES -> new Object[] {String.valueOf((int) MinimapRules.SPAWNER_RANGE)};
            case WARNING -> new Object[] {String.valueOf((int) MinimapRules.BEHIND_REACH)};
            case CONTOURS -> new Object[] {String.valueOf(MinimapRules.CONTOUR_STEP)};
            default -> new Object[0];
        };
    }

    /** Rolling land: water low, grass, forest, stone up high. */
    private static int land(double cx, double cy, boolean contours) {
        double h = height(cx, cy);
        int rgb = h < 0.3 ? 0x3F5FC8 : h < 0.36 ? 0xD8CC94 : h < 0.62 ? 0x6C9A3C : h < 0.78 ? 0x3E6A28 : 0x8A8A86;
        double north = height(cx, cy - 1);
        if (h >= 0.3) rgb = MinimapRules.shade(rgb, h > north ? 1.0 : h < north - 0.02 ? 0.71 : 0.86);
        if (contours && h >= 0.3) {
            rgb = MinimapRules.heightTint(rgb, (int) (h * 128), 40);
            if ((int) (h * 20) != (int) (north * 20)) rgb = MinimapRules.shade(rgb, 0.72);
        }
        return 0xFF000000 | rgb;
    }

    private static boolean dark(double cx, double cy) {
        double h = height(cx, cy);
        return h >= 0.62 && h < 0.78;
    }

    private static double height(double cx, double cy) {
        double v = Math.sin(cx * 0.21) * 0.5 + Math.cos(cy * 0.17 + cx * 0.05) * 0.35 + Math.sin((cx + cy) * 0.11) * 0.25;
        return Math.max(0, Math.min(1, 0.5 + v * 0.45));
    }

    private static void pip(Canvas c, int x, int y, int argb, boolean lit) {
        if (lit) c.fill(x - 3, y - 3, x + 4, y + 4, 0x90FF5040);
        c.fill(x - 2, y - 2, x + 2, y + 2, 0xFF100C08);
        c.fill(x - 1, y - 1, x + 1, y + 1, argb);
    }

    private static void gem(Canvas c, int x, int y, int argb, boolean lit) {
        if (lit) c.fill(x - 3, y - 4, x + 4, y + 5, 0x60FFFFFF);
        c.fill(x - 1, y - 2, x + 2, y + 3, 0xFF100C08);
        c.fill(x, y - 2, x + 1, y + 3, argb);
        c.fill(x - 1, y - 1, x + 2, y + 2, argb);
    }

    private static void box(Canvas c, int x, int y, boolean lit) {
        if (lit) c.fill(x - 3, y - 3, x + 3, y + 3, 0x60FFFFFF);
        c.fill(x - 2, y - 2, x + 2, y + 2, 0xFF100C08);
        c.fill(x - 1, y - 1, x + 1, y + 1, 0xFFC89A4A);
    }

    private static void flag(Canvas c, int x, int y, int argb) {
        c.fill(x, y - 5, x + 1, y + 2, 0xFFB08A60);
        c.fill(x + 1, y - 5, x + 5, y - 2, argb);
    }

    private static void hearth(Canvas c, int x, int y, boolean lit) {
        if (lit) c.fill(x - 4, y - 5, x + 5, y + 5, 0x60FFFFFF);
        c.fill(x - 2, y, x + 3, y + 3, 0xFFF0A040);
        c.fill(x - 1, y - 2, x + 2, y, 0xFFF0A040);
        c.fill(x, y + 1, x + 1, y + 3, 0xFF3A1A08);
    }

    private static void cross(Canvas c, int x, int y, boolean lit) {
        if (lit) c.fill(x - 3, y - 4, x + 4, y + 4, 0x60FFFFFF);
        c.fill(x, y - 3, x + 1, y + 3, 0xFFE8E0D0);
        c.fill(x - 2, y - 1, x + 3, y, 0xFFE8E0D0);
    }
}
