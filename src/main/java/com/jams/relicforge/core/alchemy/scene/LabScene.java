package com.jams.relicforge.core.alchemy.scene;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * What an alchemy lab stage draws inside its panel (rf207), on a {@link Canvas} so the same pictures show on screen
 * ({@code client.alchemy.LabScreen} through {@code GuiCanvas}) and in offline previews ({@code tools/ui_preview/
 * LabPreview}). A scene owns its game and the animation around it: the screen feeds it input, calls {@link #tick}
 * twenty times a second, plays the sounds the tick asks for ({@link #cues}), and draws it.
 *
 * Coordinates are the panel's: (0, 0) is its top-left corner, {@link #W} wide.
 */
public abstract class LabScene<C extends Enum<C>> {
    public static final int W = 260;
    public static final int TEXT = 0xFFD8CFEA, MUTED = 0xFF8E84A3, GOOD = 0xFF6BE08A, WARN = 0xFFE8D25A, BAD = 0xFFE0524D,
            EMBER = 0xFFE89A3C, DEEP = 0xFF0F0D14, WHITE = 0xFFFFFFFF, GOLD = 0xFFFFD86B;

    /** The reagents, as the screen names them (plain text) and as items. */
    protected final List<String> names;
    protected final List<Icon> icons;
    /** The brew's colour so far, opaque. */
    protected final int brew;
    private final List<C> cues = new ArrayList<>();
    protected int t;

    protected LabScene(List<String> names, List<Icon> icons, int brewColour) {
        this.names = List.copyOf(names);
        this.icons = List.copyOf(icons);
        this.brew = 0xFF000000 | brewColour;
    }

    /** Asks the screen for a sound (or a jolt) after this tick. */
    protected void cue(C cue) {
        cues.add(cue);
    }

    /** The cues raised since the last call, oldest first. */
    public List<C> cues() {
        List<C> out = List.copyOf(cues);
        cues.clear();
        return out;
    }

    public int ticks() {
        return t;
    }

    // --- the tool in the bowl, and the bits flying about ------------------------------------------------

    private boolean toolHeld;
    private double toolX, toolY;
    private final List<double[]> bits = new ArrayList<>(); // x, y, vx, vy, age, life, colour, size, gravity
    private final List<Object[]> pops = new ArrayList<>(); // key, x, y, colour, age

    /** The bowl the tool circles in, in panel coordinates (scenes without one leave it far off). */
    public int bowlX() {
        return -1000;
    }

    public int bowlY() {
        return -1000;
    }

    public int bowlR() {
        return 0;
    }

    /** Where the mouse holds the tool (panel coordinates), or not held. */
    public void tool(boolean held, double x, double y) {
        toolHeld = held;
        toolX = x;
        toolY = y;
    }

    /** The tool's head: under the mouse while held (kept inside the bowl), else circling on its own. */
    protected double[] toolAt(int x, int y, double autoAngle) {
        double r = bowlR() * 0.55;
        if (toolHeld) {
            double dx = toolX - bowlX(), dy = toolY - bowlY(), d = Math.hypot(dx, dy);
            double k = d > r ? r / d : 1;
            return new double[]{x + bowlX() + dx * k, y + bowlY() + dy * k};
        }
        return new double[]{x + bowlX() + Math.cos(autoAngle) * r, y + bowlY() + Math.sin(autoAngle) * r * 0.6};
    }

    /** A bit of something flying (panel coordinates): dust, a droplet, a spark, a puff of steam. */
    protected void bit(double x, double y, double vx, double vy, int life, int colour, int size, double gravity) {
        if (bits.size() < 400) bits.add(new double[]{x, y, vx, vy, 0, life, colour, size, gravity});
    }

    /** A word that rises from (x, y) and fades: "Perfect!" over a good tip. */
    protected void pop(String key, int x, int y, int colour) {
        pops.add(new Object[]{key, x, y, colour, 0});
    }

    /** Moves the bits and words on; call once a tick. */
    protected void tickBits() {
        t++;
        bits.removeIf(b -> {
            b[0] += b[2];
            b[1] += b[3];
            b[3] += b[8];
            b[2] *= 0.96;
            return ++b[4] >= b[5];
        });
        pops.removeIf(p -> (int) (p[4] = (int) p[4] + 1) > 26);
    }

    protected void drawBits(Canvas c, int x, int y) {
        for (double[] b : bits) {
            double fade = 1 - b[4] / b[5];
            int s = (int) b[7];
            if (b[0] < 1 || b[1] < 1 || b[0] + s > W - 1 || b[1] + s > height() - 1) continue; // kept inside the panel
            int bx = x + (int) Math.round(b[0]), by = y + (int) Math.round(b[1]);
            c.fill(bx, by, bx + s, by + s, alpha((int) (long) b[6], ((int) (long) b[6] >>> 24) / 255.0 * Math.min(1, fade * 1.6)));
        }
    }

    protected void drawPops(Canvas c, int x, int y, float partial) {
        for (Object[] p : pops) {
            double age = (int) p[4] + partial;
            int colour = alpha((int) p[3], Math.min(1, (26 - age) / 10));
            if ((colour >>> 24) < 16) continue; // the game's font draws a nearly clear colour solid
            String key = (String) p[0];
            int w = c.width(key);
            c.text(key, x + (int) p[1] - w / 2 + 1, y + (int) p[2] - (int) (age * 0.8) + 1, alpha(0xFF000000, ((colour >>> 24) / 255.0) * 0.7));
            c.text(key, x + (int) p[1] - w / 2, y + (int) p[2] - (int) (age * 0.8), colour);
        }
    }

    /** The game's score, 0..1, once it's over. */
    public abstract double score();

    public abstract boolean done();

    /** The results card. */
    public abstract com.jams.relicforge.core.workshop.StageReport report();

    /** The panel's height. */
    public abstract int height();

    /**
     * @param x       the panel's left edge
     * @param y       the panel's top edge
     * @param partial the part tick
     */
    public abstract void draw(Canvas c, int x, int y, float partial);

    // --- drawing helpers ---------------------------------------------------------------------------

    public static int lerp(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    /** {@code argb} with its alpha set to {@code a} (0..1). */
    public static int alpha(int argb, double a) {
        return (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | argb & 0xFFFFFF;
    }

    /** A colour of the wheel (hue 0..1), opaque. */
    public static int hue(double hue, float saturation, float value) {
        double h = (((hue % 1) + 1) % 1) * 6;
        int i = (int) h % 6;
        double f = h - Math.floor(h), p = value * (1 - saturation), q = value * (1 - f * saturation), u = value * (1 - (1 - f) * saturation);
        double r, g, b;
        switch (i) {
            case 0 -> { r = value; g = u; b = p; }
            case 1 -> { r = q; g = value; b = p; }
            case 2 -> { r = p; g = value; b = u; }
            case 3 -> { r = p; g = q; b = value; }
            case 4 -> { r = u; g = p; b = value; }
            default -> { r = value; g = p; b = q; }
        }
        return 0xFF000000 | (int) (r * 255) << 16 | (int) (g * 255) << 8 | (int) (b * 255);
    }

    /** A filled disc. */
    public static void disc(Canvas c, int cx, int cy, double r, int colour) {
        int ri = (int) Math.ceil(r);
        for (int dy = -ri; dy <= ri; dy++) {
            int w = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
            if (w > 0) c.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, colour);
        }
    }

    /** A filled ellipse. */
    public static void oval(Canvas c, int cx, int cy, double rx, double ry, int colour) {
        int ri = (int) Math.ceil(ry);
        for (int dy = -ri; dy <= ri; dy++) {
            double k = 1 - (dy * dy) / (ry * ry);
            if (k <= 0) continue;
            int w = (int) Math.floor(rx * Math.sqrt(k));
            c.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, colour);
        }
    }

    public static void ring(Canvas c, int cx, int cy, double r, int colour, int thickness) {
        int steps = Math.max(24, (int) (r * 4));
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            c.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    /** An arc of a ring from angle {@code a0} to {@code a1} (radians, clockwise from the right), {@code thickness} deep inwards. */
    public static void arc(Canvas c, int cx, int cy, double r, double a0, double a1, int colour, int thickness) {
        int steps = Math.max(4, (int) (Math.abs(a1 - a0) * r * 1.6));
        for (int i = 0; i <= steps; i++) {
            double a = a0 + (a1 - a0) * i / steps;
            for (int k = 0; k < thickness; k++) {
                double rr = r - k;
                int x = cx + (int) Math.round(Math.cos(a) * rr), y = cy + (int) Math.round(Math.sin(a) * rr);
                c.fill(x, y, x + 1, y + 1, colour);
            }
        }
    }

    public static void line(Canvas c, double x0, double y0, double x1, double y1, int colour, int thickness) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(len));
        for (int i = 0; i <= steps; i++) {
            double k = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * k), y = (int) Math.round(y0 + (y1 - y0) * k);
            c.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    /** A cheap hash in 0..1 for scattering things the same way every frame. */
    protected static double hash(long i, long salt) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (salt * 0xBF58476D1CE4E5B9L);
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return ((h >>> 11) & 0xFFFFF) / (double) 0x100000;
    }

    /** One line of text, cut short with "..." past {@code maxW}. Plain text is drawn as is; a key starting "=" too. */
    protected static int text(Canvas c, String key, int x, int y, int maxW, int colour, Object... args) {
        int w = c.width(key, args);
        if (w <= maxW || !key.startsWith("=")) {
            c.text(key, x, y, colour, args);
            return w;
        }
        String s = key.substring(1);
        while (!s.isEmpty() && c.width("=" + s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return c.text("=" + s + "...", x, y, colour);
    }

    /** {@link #text} centred on {@code cx}, kept inside the panel. */
    protected static void centred(Canvas c, String key, int cx, int y, int colour, int panelX, Object... args) {
        int w = Math.min(W - 12, c.width(key, args));
        text(c, key, Math.max(panelX + 6, Math.min(panelX + W - 6 - w, cx - w / 2)), y, W - 12, colour, args);
    }

    /** A horizontal meter with a label over it. */
    protected static void meter(Canvas c, int x, int y, int w, double value, int colour, String label, Object... args) {
        c.fill(x, y, x + w, y + 6, DEEP);
        c.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, value))), y + 6, colour);
        c.text(label, x, y - 10, MUTED, args);
    }

    /** The reagent's plain name as a canvas key. */
    protected String name(int i) {
        return i < 0 || i >= names.size() ? "=" : "=" + names.get(i);
    }

    protected Icon icon(int i) {
        return i < 0 || i >= icons.size() ? null : icons.get(i);
    }

    /** The reagents down the side: done ones with their score's colour, the current one bright. */
    protected void reagentList(Canvas c, int x, int y, int w, int current, java.util.function.IntToDoubleFunction scoreOf, int rows) {
        int n = names.size();
        int first = Math.max(0, Math.min(n - rows, current - rows / 2));
        for (int k = 0; k < Math.min(rows, n); k++) {
            int i = first + k;
            int yy = y + k * 11;
            int colour = i == current ? WHITE : i < current ? MUTED : TEXT;
            if (i < current) {
                double s = scoreOf.applyAsDouble(i);
                c.fill(x, yy + 1, x + 5, yy + 7, s >= 0.85 ? GOOD : s >= 0.5 ? WARN : BAD);
            } else if (i == current) {
                c.text("=›", x, yy, EMBER);
            }
            text(c, name(i), x + 8, yy, w - 8, colour);
        }
    }
}
