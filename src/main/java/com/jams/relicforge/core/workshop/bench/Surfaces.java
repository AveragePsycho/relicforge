package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;

/**
 * The surfaces a forge game is played on (minigame visual pass): pixel textures at the size Minecraft draws its own
 * blocks in a menu, so a game reads as the station it is played at. Kiln brick for the Casting Forge and the anvil's
 * hearth, oak boards for the benches, smooth stone for the grindstone and trough, deep slate for the Soul Font and the
 * circles, and iron plate for machine faces. Each one is lit by {@link #light}, warm from a fire or cool from a window.
 */
public final class Surfaces {
    private Surfaces() {}

    public enum Kind { KILN, OAK, STONE, SLATE, IRON, DARK_OAK }

    /** Fills the box with {@code kind}'s texture; {@code seed} fixes its pattern. */
    public static void fill(Canvas c, Kind kind, int x, int y, int w, int h, int seed) {
        switch (kind) {
            case KILN -> bricks(c, x, y, w, h, seed, 0xFF6E3328, 0xFF2A1612, 12, 5);
            case OAK -> planks(c, x, y, w, h, seed, 0xFF9C7A4A, 0xFF4A3420);
            case DARK_OAK -> planks(c, x, y, w, h, seed, 0xFF4E3620, 0xFF22160C);
            case STONE -> slabs(c, x, y, w, h, seed, 0xFF7E7E7E, 0xFF4A4A4C);
            case SLATE -> bricks(c, x, y, w, h, seed, 0xFF3A3A44, 0xFF18181E, 8, 8);
            case IRON -> plate(c, x, y, w, h, seed);
        }
    }

    /** Coursed brick: staggered rows, each brick its own shade, a lit top and a shaded foot, a few pits. */
    public static void bricks(Canvas c, int x, int y, int w, int h, int seed, int face, int mortar, int bw, int bh) {
        c.fill(x, y, x + w, y + h, mortar);
        int rows = (h + bh) / (bh + 1) + 1;
        for (int r = 0; r < rows; r++) {
            int by = y + r * (bh + 1);
            int off = (r % 2) * (bw + 1) / 2;
            for (int bx = x - off; bx < x + w; bx += bw + 1) {
                int x0 = Math.max(x, bx), x1 = Math.min(x + w, bx + bw), y0 = Math.max(y, by), y1 = Math.min(y + h, by + bh);
                if (x1 <= x0 || y1 <= y0) continue;
                double n = Px.noise(bx, by, seed);
                int col = Px.mix(Px.darker(face, 0.18), Px.lighter(face, 0.12), n);
                c.fill(x0, y0, x1, y1, col);
                if (by >= y) c.fill(x0, y0, x1, y0 + 1, Px.lighter(col, 0.18));
                if (by + bh <= y + h) c.fill(x0, y1 - 1, x1, y1, Px.darker(col, 0.25));
                for (int k = 0; k < 2; k++) {
                    int px = bx + 1 + (Px.hash(bx, by, seed + k) & 0x7FFF) % Math.max(1, bw - 2), py = by + 1 + (Px.hash(by, bx, seed + k) & 0x7FFF) % Math.max(1, bh - 2);
                    if (px >= x0 && px < x1 && py >= y0 && py < y1) c.fill(px, py, px + 1, py + 1, Px.darker(col, 0.3));
                }
            }
        }
    }

    /** Boards running across, each its own shade, with grain streaks, end joints and nail heads. */
    public static void planks(Canvas c, int x, int y, int w, int h, int seed, int face, int gap) {
        c.fill(x, y, x + w, y + h, gap);
        int bh = 7;
        for (int r = 0; (r * (bh + 1)) < h; r++) {
            int by = y + r * (bh + 1), y1 = Math.min(y + h, by + bh);
            int joint = x + 18 + (Px.hash(r, 1, seed) & 0x7FFF) % Math.max(1, w - 30);
            for (int part = 0; part < 2; part++) {
                int x0 = part == 0 ? x : joint + 1, x1 = part == 0 ? joint : x + w;
                if (x1 <= x0) continue;
                int col = Px.mix(Px.darker(face, 0.14), Px.lighter(face, 0.08), Px.noise(r, part, seed));
                c.fill(x0, by, x1, y1, col);
                c.fill(x0, by, x1, by + 1, Px.lighter(col, 0.14));
                // Grain: a few long streaks a shade darker.
                for (int k = 0; k < 3; k++) {
                    int gy = by + 1 + (Px.hash(r, k + part * 7, seed) & 0x7FFF) % Math.max(1, bh - 2);
                    int gx = x0 + (Px.hash(k, r + part, seed) & 0x7FFF) % Math.max(1, (x1 - x0) / 2 + 1);
                    int gl = Math.min(x1 - gx, 8 + (Px.hash(gx, gy, seed) & 0x7FFF) % 24);
                    if (gy < y1 && gl > 0) c.fill(gx, gy, gx + gl, gy + 1, Px.darker(col, 0.16));
                }
                if (x1 - x0 > 8 && y1 - by > 4) {
                    nail(c, x0 + 2, by + 3);
                    nail(c, x1 - 3, by + 3);
                }
            }
        }
    }

    private static void nail(Canvas c, int x, int y) {
        c.fill(x, y, x + 1, y + 1, 0xFF2C2620);
        c.fill(x, y - 1, x + 1, y, 0x40FFFFFF);
    }

    /** Large dressed stone slabs with fine speckle. */
    public static void slabs(Canvas c, int x, int y, int w, int h, int seed, int face, int joint) {
        c.fill(x, y, x + w, y + h, joint);
        int sw = 24, sh = 16;
        for (int r = 0; r * (sh + 1) < h; r++) {
            int sy = y + r * (sh + 1), off = (r % 2) * 11;
            for (int sx = x - off; sx < x + w; sx += sw + 1) {
                int x0 = Math.max(x, sx), x1 = Math.min(x + w, sx + sw), y0 = sy, y1 = Math.min(y + h, sy + sh);
                if (x1 <= x0 || y1 <= y0) continue;
                int col = Px.mix(Px.darker(face, 0.1), Px.lighter(face, 0.06), Px.noise(sx, sy, seed));
                c.fill(x0, y0, x1, y1, col);
                c.fill(x0, y0, x1, y0 + 1, Px.lighter(col, 0.2));
                c.fill(x0, y1 - 1, x1, y1, Px.darker(col, 0.2));
                for (int k = 0; k < 6; k++) {
                    int px = x0 + (Px.hash(sx, k, seed) & 0x7FFF) % Math.max(1, x1 - x0), py = y0 + (Px.hash(k, sy, seed) & 0x7FFF) % Math.max(1, y1 - y0);
                    c.fill(px, py, px + 1, py + 1, (k & 1) == 0 ? Px.darker(col, 0.15) : Px.lighter(col, 0.1));
                }
            }
        }
    }

    /** Riveted iron plate, brushed. */
    public static void plate(Canvas c, int x, int y, int w, int h, int seed) {
        c.fill(x, y, x + w, y + h, 0xFF3C3E44);
        for (int yy = y; yy < y + h; yy += 2) c.fill(x, yy, x + w, yy + 1, Px.noise(0, yy, seed) > 0.5 ? 0x10FFFFFF : 0x10000000);
        for (int px = x + 4; px < x + w - 2; px += 20) {
            rivet(c, px, y + 3);
            rivet(c, px, y + h - 5);
        }
    }

    /** A domed rivet head, 2 by 2. */
    public static void rivet(Canvas c, int x, int y) {
        c.fill(x, y, x + 2, y + 2, 0xFF6A6C72);
        c.fill(x, y, x + 1, y + 1, 0xFFB0B4BC);
        c.fill(x + 1, y + 1, x + 2, y + 2, 0xFF26282C);
    }

    /**
     * Light on a surface: {@code dark} 0 to 1 dims it all, then a pool of {@code warm} light (ARGB, alpha its
     * strength) falls round ({@code lx, ly}), and the walls fall into shadow.
     */
    public static void light(Canvas c, int x, int y, int w, int h, double dark, double lx, double ly, double r, int warm) {
        if (dark > 0) c.fill(x, y, x + w, y + h, Px.alpha(0xFF000000, dark));
        c.clip(x, y, w, h);
        Px.glow(c, lx, ly, r, r * 0.75, warm);
        c.unclip();
        Px.vignette(c, x, y, w, h, Math.min(14, Math.min(w, h) / 5), 200);
    }

    /** A shelf edge across the scene: a lip of {@code kind} that the bench's things stand on. */
    public static void ledge(Canvas c, int x, int y, int w, int face) {
        c.fill(x, y, x + w, y + 3, face);
        c.fill(x, y, x + w, y + 1, Px.lighter(face, 0.3));
        c.fill(x, y + 3, x + w, y + 4, Px.darker(face, 0.6));
        c.fill(x, y + 4, x + w, y + 6, 0x50000000);
    }
}
