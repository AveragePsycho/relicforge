package com.jams.relicforge.core.guide;

/** Shapes and colours the guide's pictures share, all made of {@link Canvas#fill}s. */
public final class Draw {
    private Draw() {}

    // rf318: the walnut-and-brass look of ForgeFrame (the J sheet, the radial menu), so the book matches the other screens.
    public static final int TEXT = 0xFFE9DFC8, MUTED = 0xFF9A8F7C, EMBER = 0xFFE89A3C, GOOD = 0xFF6BE08A, WARN = 0xFFE8D25A,
            BAD = 0xFFE0524D, DEEP = 0xFF0E0A07, FRAME = 0xFF4E3B27, CARD = 0xFF231A12, ICE = 0xFF5FD4E0, WHITE = 0xFFFFFFFF,
            MANA = 0xFF4A8CFF, STAMINA = 0xFFF2C14E;
    /** Chrome: a brighter brass edge, the page's paper, the picture's stage, an inset and a meter's track. */
    public static final int EDGE = 0xFF7A6040, PAPER = 0xFF2A2018, STAGE = 0xFF120D09, INSET = 0xFF4A3A28, TRACK = 0xFF2A2018,
            BRASS = 0xFFB08A48, BRASS_LIGHT = 0xFFE8C77A, BRASS_DARK = 0xFF5A4630;

    /** The rank colours, Common to Mythic (the tooltip colours). */
    public static final String[] RANKS = {"common", "uncommon", "rare", "fabled", "mythic"};
    private static final int[] RANK_COLOURS = {0xFFFFFFFF, 0xFF55FF55, 0xFF55FFFF, 0xFFFF55FF, 0xFFFFAA00};

    /** The tiers, Crude to Resonant, and their trim colours. */
    public static final String[] TIERS = {"crude", "tempered", "resonant"};
    private static final int[] TIER_COLOURS = {0xFFE89A3C, 0xFF5FE0E8, 0xFFB76BFF};

    public static int rank(int i) {
        return RANK_COLOURS[Math.max(0, Math.min(4, i))];
    }

    public static int rank(String id) {
        for (int i = 0; i < RANKS.length; i++) if (RANKS[i].equals(id)) return RANK_COLOURS[i];
        return WHITE;
    }

    public static int tier(int i) {
        return TIER_COLOURS[Math.max(0, Math.min(2, i))];
    }

    public static int alpha(int argb, double a) {
        int base = argb >>> 24;
        return (int) Math.round(Math.max(0, Math.min(1, a)) * base) << 24 | (argb & 0xFFFFFF);
    }

    public static int lerp(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return (int) (aa + (ba - aa) * t) << 24 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    /** The colour of hot iron, cold (0) to white hot (1) (as the workpiece glows). */
    public static int heat(double h) {
        int[][] stops = {{0x6A, 0x2A, 0x1E}, {0xA8, 0x28, 0x10}, {0xFF, 0xB0, 0x40}, {0xFF, 0xF4, 0xC8}};
        double x = Math.max(0, Math.min(1, h)) * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) x);
        double f = x - i;
        int r = (int) Math.round(stops[i][0] + (stops[i + 1][0] - stops[i][0]) * f);
        int g = (int) Math.round(stops[i][1] + (stops[i + 1][1] - stops[i][1]) * f);
        int b = (int) Math.round(stops[i][2] + (stops[i + 1][2] - stops[i][2]) * f);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** A box with a one-pixel border. */
    public static void box(Canvas c, int x, int y, int w, int h, int fill, int edge) {
        c.fill(x - 1, y - 1, x + w + 1, y + h + 1, edge);
        c.fill(x, y, x + w, y + h, fill);
    }

    /** A rectangle's outline only. */
    public static void outline(Canvas c, int x, int y, int w, int h, int colour) {
        c.fill(x, y, x + w, y + 1, colour);
        c.fill(x, y + h - 1, x + w, y + h, colour);
        c.fill(x, y + 1, x + 1, y + h - 1, colour);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, colour);
    }

    /** An item slot like the inventory's: dark inset, an 18 px square for a 16 px item at (x + 1, y + 1). */
    public static void slot(Canvas c, int x, int y) {
        c.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        c.fill(x, y, x + 17, y + 1, 0xFF373737);
        c.fill(x, y, x + 1, y + 17, 0xFF373737);
        c.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
        c.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
    }

    /** A dark slot, for the guide's own panels. */
    public static void socket(Canvas c, int x, int y, int size, int glow) {
        c.fill(x - 1, y - 1, x + size + 1, y + size + 1, glow);
        c.fill(x, y, x + size, y + size, STAGE);
    }

    /** A meter: a dark track and a fill of {@code value} (0..1). */
    public static void bar(Canvas c, int x, int y, int w, int h, double value, int colour) {
        c.fill(x, y, x + w, y + h, DEEP);
        c.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, value))), y + h, colour);
    }

    /** A right-pointing arrow, {@code len} long, with a pulse running along it. */
    public static void arrow(Canvas c, int x, int y, int len, int colour, float time) {
        c.fill(x, y - 1, x + len - 4, y + 1, colour);
        for (int i = 0; i < 4; i++) c.fill(x + len - 4 + i, y - 3 + i, x + len - 3 + i, y + 3 - i, colour);
        int p = (int) ((time * 1.2f) % (len + 6)) - 3;
        if (p >= 0 && p < len - 4) c.fill(x + p, y - 1, x + Math.min(len - 4, p + 3), y + 1, WHITE);
    }

    /** A downward arrow. */
    public static void arrowDown(Canvas c, int x, int y, int len, int colour) {
        c.fill(x - 1, y, x + 1, y + len - 4, colour);
        for (int i = 0; i < 4; i++) c.fill(x - 3 + i, y + len - 4 + i, x + 3 - i, y + len - 3 + i, colour);
    }

    /** A "+" sign centred on (x, y). */
    public static void plus(Canvas c, int x, int y, int colour) {
        c.fill(x - 3, y - 1, x + 4, y + 1, colour);
        c.fill(x - 1, y - 3, x + 1, y + 4, colour);
    }

    /** Text centred on {@code cx}. */
    public static int centred(Canvas c, String key, int cx, int y, int colour, Object... args) {
        int w = c.width(key, args);
        c.text(key, cx - w / 2, y, colour, args);
        return w;
    }

    /** A label on a dark pill, centred on {@code cx}. */
    public static void pill(Canvas c, String key, int cx, int y, int colour, Object... args) {
        int w = c.width(key, args);
        c.fill(cx - w / 2 - 3, y - 2, cx + w / 2 + 4, y + 10, 0xD0000000);
        c.text(key, cx - w / 2, y, colour, args);
    }

    /** A rank's name as a coloured chip, centred on {@code cx}. */
    public static void rankChip(Canvas c, int rank, int cx, int y) {
        String key = "rarity.relicforge." + RANKS[rank];
        int w = c.width(key), col = rank(rank);
        c.fill(cx - w / 2 - 4, y - 2, cx + w / 2 + 5, y + 10, alpha(col, 0.22));
        c.fill(cx - w / 2 - 4, y + 10, cx + w / 2 + 5, y + 11, col);
        c.text(key, cx - w / 2, y, col);
    }

    /** A keyboard key or mouse button, lit when {@code down}; returns its width. */
    public static int key(Canvas c, String label, int x, int y, boolean down) {
        int w = Math.max(14, c.width(label) + 8);
        int dy = down ? 1 : 0;
        c.fill(x, y + 2, x + w, y + 15, 0xFF140E0A);
        c.fill(x, y + dy, x + w, y + 13 + dy, down ? 0xFFF2C14E : EDGE);
        c.fill(x + 1, y + 1 + dy, x + w - 1, y + 12 + dy, down ? 0xFFFFE08A : FRAME);
        c.text(label, x + (w - c.width(label)) / 2 + 1, y + 3 + dy, down ? 0xFF2A1A0A : TEXT);
        return w;
    }

    /** A mouse, its left button lit when {@code down}. */
    public static void mouse(Canvas c, int x, int y, boolean down) {
        c.fill(x, y, x + 12, y + 17, EDGE);
        c.fill(x + 1, y + 1, x + 11, y + 16, FRAME);
        c.fill(x + 1, y + 1, x + 6, y + 7, down ? 0xFFFFE08A : INSET);
        c.fill(x + 6, y + 1, x + 7, y + 7, EDGE);
        c.fill(x + 1, y + 7, x + 11, y + 8, EDGE);
    }

    /** A pointer (an arrow cursor) with its tip at (x, y); pressed draws a small ring. */
    public static void cursor(Canvas c, int x, int y, boolean pressed) {
        if (pressed) {
            ring(c, x, y, 5, 0xA0FFFFFF, 1);
        }
        int[] rows = {1, 2, 3, 4, 5, 6, 7, 4, 2};
        for (int i = 0; i < rows.length; i++) {
            c.fill(x - 1, y + i - 1, x + rows[i] + 1, y + i + 1, 0xFF000000);
        }
        for (int i = 0; i < rows.length; i++) c.fill(x, y + i, x + rows[i], y + i + 1, WHITE);
    }

    public static void ring(Canvas c, double cx, double cy, double r, int colour, int thickness) {
        int steps = Math.max(24, (int) (r * 5));
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            int x = (int) Math.round(cx + Math.cos(a) * r), y = (int) Math.round(cy + Math.sin(a) * r);
            c.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    /** A ring drawn in dashes. */
    public static void dashedRing(Canvas c, double cx, double cy, double rx, double ry, int colour, float phase) {
        int steps = Math.max(24, (int) (Math.max(rx, ry) * 3));
        for (int i = 0; i < steps; i++) {
            if (((i + (int) phase) / 2) % 2 == 0) continue;
            double a = Math.PI * 2 * i / steps;
            int x = (int) Math.round(cx + Math.cos(a) * rx), y = (int) Math.round(cy + Math.sin(a) * ry);
            c.fill(x, y, x + 1, y + 1, colour);
        }
    }

    public static void line(Canvas c, double x0, double y0, double x1, double y1, int colour, int thickness) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(len));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t);
            c.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    /** A filled disc. */
    public static void disc(Canvas c, double cx, double cy, double r, int colour) {
        int ri = (int) Math.ceil(r);
        for (int dy = -ri; dy <= ri; dy++) {
            double half = Math.sqrt(Math.max(0, r * r - dy * dy));
            if (half <= 0) continue;
            c.fill((int) Math.round(cx - half), (int) Math.round(cy + dy), (int) Math.round(cx + half), (int) Math.round(cy + dy) + 1, colour);
        }
    }

    /** A pixel tick mark, 7 by 5, top-left at (x, y). */
    public static void check(Canvas c, int x, int y, int colour) {
        int[] ys = {2, 3, 4, 3, 2, 1, 0};
        for (int i = 0; i < ys.length; i++) c.fill(x + i, y + ys[i], x + i + 1, y + ys[i] + 2, colour);
    }

    /** A pixel cross, 5 by 5, top-left at (x, y). */
    public static void cross(Canvas c, int x, int y, int colour) {
        for (int i = 0; i < 5; i++) {
            c.fill(x + i, y + i, x + i + 1, y + i + 1, colour);
            c.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, colour);
        }
    }

    /** A five-point sparkle, for a win. */
    public static void sparkle(Canvas c, int x, int y, int size, int colour) {
        c.fill(x - size, y, x + size + 1, y + 1, colour);
        c.fill(x, y - size, x + 1, y + size + 1, colour);
        if (size > 2) c.fill(x - 1, y - 1, x + 2, y + 2, colour);
    }

    /** A small player figure, {@code h} pixels tall, standing with its feet at (x, y). */
    public static void player(Canvas c, int x, int y, int h) {
        int u = Math.max(1, h / 8);
        c.fill(x - u, y - 8 * u, x + u, y - 6 * u, 0xFFC69680); // head
        c.fill(x - u, y - 8 * u, x + u, y - 7 * u - u / 2, 0xFF4A2E1A); // hair
        c.fill(x - u, y - 6 * u, x + u, y - 3 * u, 0xFF3FA9B5); // shirt
        c.fill(x - 2 * u, y - 6 * u, x - u, y - 3 * u, 0xFFC69680);
        c.fill(x + u, y - 6 * u, x + 2 * u, y - 3 * u, 0xFFC69680);
        c.fill(x - u, y - 3 * u, x + u, y, 0xFF3A3A8A); // legs
    }

    /** {@code value} as "1:05". */
    public static String clock(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
