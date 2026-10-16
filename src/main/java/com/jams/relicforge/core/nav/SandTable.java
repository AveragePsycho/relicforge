package com.jams.relicforge.core.nav;

import com.jams.relicforge.core.form.MeshSink;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A survey's map (rf101): a square of ground in front of the caster heaves up into a sand model of the land
 * around them, north at the top like any map, column by column out from the middle. Each column is a patch of
 * the real land at its real colour and (scaled) height, shaded like a relief so hills read. Pins stand in it
 * where people and creatures are: brass for you, blue for players, red for monsters, pale for the rest, and a
 * red flag at your waymark (on the rim pointing its way when it's off the map). When it's done it slumps back
 * into the ground, sand trickling off the edges as it goes.
 */
public final class SandTable {
    public static final int CELLS = 24;
    /** The model's width in blocks. */
    public static final double SIZE = 2.4;
    static final double RELIEF = 0.55, BASE = 0.04;
    static final int RISE_TICKS = 12, SPREAD_TICKS = 14, FALL_TICKS = 26;
    private static final int MAX_GRAINS = 220;

    public enum PinKind {
        SELF(0xC8A040), PLAYER(0x4A9BFF), HOSTILE(0xD23A2A), PASSIVE(0xE8E0C8),
        /** rf109 senses: an ore vein (a crystal in the ore's colour), a chest, your grave, your bed. */
        ORE(0xE0C050), CACHE(0x9A6A2A), GRAVE(0xE8E8E8), HOME(0xC03030),
        /** rf404: a Hive's heart or a Hold, sensed from a Scrying Orrery. */
        BLIGHT(0x9A3AC8),
        /** rf405: a ley line's course, sensed from a Scrying Orrery. */
        LEY(0x5FE0B0);

        public final int colour;

        PinKind(int colour) {
            this.colour = colour;
        }
    }

    /** A pin at world x, z. {@code id} is the entity's, so the client can keep it on the creature as it moves. */
    public record Pin(PinKind kind, int id, double x, double z, int rgb) {
        public Pin(PinKind kind, int id, double x, double z) {
            this(kind, id, x, z, -1);
        }

        /** The pin's colour: its own (an ore's), else its kind's. */
        public int colour() {
            return rgb < 0 ? kind.colour : rgb;
        }
    }

    private final double[] origin;
    private final double centreX, centreZ, span;
    private final double[] relief, reliefFrom;
    private final int[] reshapedAt;
    private final int[] colours;
    private final int lo;
    private final double range;
    private int life;
    private final double[] mark;
    private final Random rng;
    private List<Pin> pins;
    private int age;
    private final List<Grain> grains = new ArrayList<>();

    /**
     * @param origin  where the model's middle sits on the ground (world)
     * @param centreX the middle of the land it shows (world)
     * @param span    blocks of land per column
     * @param heights the land's height per column, row by row from the north-west
     * @param colours each column's colour
     * @param mark    the waymark (world x, y, z), or null
     */
    public SandTable(double[] origin, double centreX, double centreZ, double span, int[] heights, int[] colours,
                     List<Pin> pins, double[] mark, int life, long seed) {
        if (heights.length != CELLS * CELLS || colours.length != CELLS * CELLS) throw new IllegalArgumentException("cells");
        this.origin = origin.clone();
        this.centreX = centreX;
        this.centreZ = centreZ;
        this.span = span;
        this.colours = colours.clone();
        this.mark = mark == null ? null : mark.clone();
        this.life = Math.max(life, RISE_TICKS + SPREAD_TICKS + FALL_TICKS + SPREAD_TICKS);
        this.rng = new Random(seed);
        this.pins = List.copyOf(pins);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int h : heights) {
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        this.lo = lo;
        this.range = Math.max(10, hi - lo);
        relief = new double[heights.length];
        for (int i = 0; i < heights.length; i++) relief[i] = reliefOf(heights[i]);
        reliefFrom = relief.clone();
        reshapedAt = new int[heights.length];
        java.util.Arrays.fill(reshapedAt, -1000);
    }

    private double reliefOf(int height) {
        return clamp(BASE + RELIEF * (height - lo) / range, 0.01, BASE + RELIEF * 1.6);
    }

    // --- World Shaper (rf112) ---------------------------------------------------------------------

    static final int RESHAPE_TICKS = 10;

    /**
     * The land changed under the model (World Shaper): columns heave to their new heights over a moment, on the
     * scale the model was raised with, so the rest of it holds still.
     */
    public void reshape(int[] heights, int[] colours) {
        double t = age;
        for (int k = 0; k < relief.length; k++) {
            double now = reliefOf(heights[k]);
            if (Math.abs(now - relief[k]) < 1e-6 && this.colours[k] == colours[k]) continue;
            reliefFrom[k] = shown(k, t);
            relief[k] = now;
            this.colours[k] = colours[k];
            reshapedAt[k] = age;
            // Sand spills off a column as it heaves or sinks.
            int i = k % CELLS, j = k / CELLS;
            for (int n = 0; n < 4 && grains.size() < MAX_GRAINS; n++) {
                double[] p = cellCentre(i, j);
                p[0] += (rng.nextDouble() - 0.5) * SIZE / CELLS;
                p[2] += (rng.nextDouble() - 0.5) * SIZE / CELLS;
                p[1] = origin[1] + Math.max(reliefFrom[k], now);
                double a = rng.nextDouble() * Math.PI * 2;
                grains.add(new Grain(p, new double[]{Math.cos(a) * 0.012, 0.02, Math.sin(a) * 0.012},
                        shade(colours[k], 0.85 + rng.nextDouble() * 0.3)));
            }
        }
    }

    /** Keeps the model standing at least {@code ticks} more before it slumps. */
    public void extend(int ticks) {
        life = Math.max(life, age + ticks + FALL_TICKS + SPREAD_TICKS);
    }

    /**
     * The column a look ray meets on the fully raised model, as {@code {i, j}}, or null if it misses. Marched in
     * small steps so a tall column in front hides the low one behind it, as the eye sees it.
     */
    public int[] aim(double[] eye, double[] dir, double reach) {
        double len = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        if (len < 1e-9) return null;
        double step = 0.01;
        for (double s = 0; s <= reach; s += step) {
            double x = eye[0] + dir[0] / len * s, y = eye[1] + dir[1] / len * s, z = eye[2] + dir[2] / len * s;
            int i = cellAt(x - origin[0]), j = cellAt(z - origin[2]);
            if (i < 0 || j < 0) continue;
            if (y <= origin[1] + relief[j * CELLS + i]) return new int[]{i, j};
        }
        return null;
    }

    /** The middle of column (i, j)'s patch of real land (world x, z). */
    public double[] landAt(int i, int j) {
        return new double[]{centreX + (i + 0.5 - CELLS / 2.0) * span, centreZ + (j + 0.5 - CELLS / 2.0) * span};
    }

    public double span() {
        return span;
    }

    /** Relief shown for column k at time t, heaving from where it was to where it is after a reshape. */
    private double shown(int k, double t) {
        double f = smooth((t - reshapedAt[k]) / RESHAPE_TICKS);
        return reliefFrom[k] + (relief[k] - reliefFrom[k]) * f;
    }

    /** Blocks of land shown by the cells for a survey of {@code radius}. */
    public static double span(double radius) {
        return radius * 2 / CELLS;
    }

    public void setPins(List<Pin> pins) {
        this.pins = List.copyOf(pins);
    }

    public List<Pin> pins() {
        return pins;
    }

    public double[] origin() {
        return origin.clone();
    }

    public int age() {
        return age;
    }

    public boolean gone() {
        return age >= life && grains.isEmpty();
    }

    // --- the shape over time --------------------------------------------------------------------

    /** How far up column (i, j) has risen, 0 to 1, at time t: out from the middle, then back down at the end. */
    double raised(int i, int j, double t) {
        double c = (CELLS - 1) / 2.0;
        double d = Math.min(1, Math.hypot(i - c, j - c) / (CELLS / 2.0));
        double up = smooth((t - d * SPREAD_TICKS) / RISE_TICKS);
        // It slumps from the rim inwards.
        double fallStart = life - FALL_TICKS - SPREAD_TICKS + (1 - d) * SPREAD_TICKS;
        double down = smooth((t - fallStart) / FALL_TICKS);
        return up * (1 - down);
    }

    /** The height of the model's top over the ground at column (i, j), at time t. */
    double top(int i, int j, double t) {
        return shown(j * CELLS + i, t) * raised(i, j, t);
    }

    /** Column under model-local x, z (blocks from the middle), or -1 off the model. */
    static int cellAt(double lx) {
        int i = (int) Math.floor((lx / SIZE + 0.5) * CELLS);
        return i < 0 || i >= CELLS ? -1 : i;
    }

    /** World x, z on the land to model-local x, z. */
    double[] local(double wx, double wz) {
        double scale = SIZE / (span * CELLS);
        return new double[]{(wx - centreX) * scale, (wz - centreZ) * scale};
    }

    public void tick() {
        age++;
        double t = age;
        // Sand trickles off columns as they move.
        if (grains.size() < MAX_GRAINS && age < life) {
            for (int n = 0; n < 3; n++) {
                int i = rng.nextInt(CELLS), j = rng.nextInt(CELLS);
                double now = raised(i, j, t), before = raised(i, j, t - 1);
                if (Math.abs(now - before) < 0.02) continue;
                double[] p = cellCentre(i, j);
                p[0] += (rng.nextDouble() - 0.5) * SIZE / CELLS;
                p[2] += (rng.nextDouble() - 0.5) * SIZE / CELLS;
                p[1] = origin[1] + top(i, j, t);
                int rgb = colours[j * CELLS + i];
                // At the rim they spill outward; inside they just slide down.
                double ox = p[0] - origin[0], oz = p[2] - origin[2], len = Math.max(0.01, Math.hypot(ox, oz));
                double[] v = {ox / len * 0.012 + (rng.nextDouble() - 0.5) * 0.01, 0.01, oz / len * 0.012 + (rng.nextDouble() - 0.5) * 0.01};
                grains.add(new Grain(p, v, shade(rgb, 0.85 + rng.nextDouble() * 0.3)));
            }
        }
        grains.removeIf(g -> !g.tick(this));
    }

    double groundUnder(double x, double z, double t) {
        double lx = x - origin[0], lz = z - origin[2];
        int i = cellAt(lx), j = cellAt(lz);
        return origin[1] + (i < 0 || j < 0 ? 0 : top(i, j, t));
    }

    private double[] cellCentre(int i, int j) {
        double cs = SIZE / CELLS;
        return new double[]{origin[0] - SIZE / 2 + (i + 0.5) * cs, origin[1], origin[2] - SIZE / 2 + (j + 0.5) * cs};
    }

    // --- drawing --------------------------------------------------------------------------------

    public void draw(MeshSink sink, double partial) {
        double t = age - 1 + partial;
        double cs = SIZE / CELLS, x0 = origin[0] - SIZE / 2, z0 = origin[2] - SIZE / 2, y0 = origin[1] + 0.002;
        for (int j = 0; j < CELLS; j++) {
            for (int i = 0; i < CELLS; i++) {
                double h = top(i, j, t);
                if (h < 0.004) continue;
                int rgb = colours[j * CELLS + i];
                // Relief shading: lit from the north-west.
                double nw = i > 0 && j > 0 ? relief[(j - 1) * CELLS + i - 1] : relief[j * CELLS + i];
                double light = clamp(1 + (relief[j * CELLS + i] - nw) * 3.0, 0.72, 1.22);
                double ax = x0 + i * cs, bx = ax + cs, az = z0 + j * cs, bz = az + cs, y = y0 + h;
                sink.quad(p(ax, y, az), p(bx, y, az), p(bx, y, bz), p(ax, y, bz), shade(rgb, light), 1f);
                // Sides wherever the neighbour is lower (or it's the rim), down to the neighbour's top.
                double e = i + 1 < CELLS ? top(i + 1, j, t) : 0, w = i > 0 ? top(i - 1, j, t) : 0;
                double s = j + 1 < CELLS ? top(i, j + 1, t) : 0, n = j > 0 ? top(i, j - 1, t) : 0;
                int side = shade(rgb, 0.62), sideLit = shade(rgb, 0.8);
                if (e < h) sink.quad(p(bx, y, az), p(bx, y, bz), p(bx, y0 + e, bz), p(bx, y0 + e, az), side, 1f);
                if (w < h) sink.quad(p(ax, y, bz), p(ax, y, az), p(ax, y0 + w, az), p(ax, y0 + w, bz), sideLit, 1f);
                if (s < h) sink.quad(p(bx, y, bz), p(ax, y, bz), p(ax, y0 + s, bz), p(bx, y0 + s, bz), side, 1f);
                if (n < h) sink.quad(p(ax, y, az), p(bx, y, az), p(bx, y0 + n, az), p(ax, y0 + n, az), sideLit, 1f);
            }
        }
        double settled = raised(CELLS / 2, CELLS / 2, t);
        if (settled > 0.6) {
            double pop = smooth((settled - 0.6) / 0.4);
            for (Pin pin : pins) drawPin(sink, pin, t, pop);
            if (mark != null) drawMark(sink, t, pop);
        }
        for (Grain g : grains) g.draw(sink, partial);
    }

    private void drawPin(MeshSink sink, Pin pin, double t, double pop) {
        double[] l = local(pin.x(), pin.z());
        if (Math.abs(l[0]) > SIZE / 2 - 0.02 || Math.abs(l[1]) > SIZE / 2 - 0.02) return;
        double x = origin[0] + l[0], z = origin[2] + l[1];
        double base = groundUnder(x, z, t);
        double tall = (pin.kind() == PinKind.SELF ? 0.24 : 0.17) * pop, head = pin.kind() == PinKind.SELF ? 0.045 : 0.035;
        double[] foot = {x, base, z}, tip = {x, base + tall, z};
        double w = 0.008;
        int needle = 0x9A9AA2;
        sink.quad(p(x - w, foot[1], z), p(x + w, foot[1], z), p(x + w, tip[1], z), p(x - w, tip[1], z), needle, 1f);
        sink.quad(p(x, foot[1], z - w), p(x, foot[1], z + w), p(x, tip[1], z + w), p(x, tip[1], z - w), needle, 1f);
        int rgb = pin.colour();
        switch (pin.kind()) {
            case ORE -> {
                // A little crystal: a tall diamond with a second turned through it.
                diamond(sink, tip, head * 1.3 * pop, rgb);
                double[] up = {tip[0], tip[1] + head * 0.6 * pop, tip[2]};
                diamond(sink, up, head * 0.8 * pop, shade(rgb, 1.2));
            }
            case CACHE, HOME -> cube(sink, tip, head * 1.1 * pop, rgb);
            case GRAVE -> {
                // A small headstone cross.
                double r = head * pop;
                sink.quad(p(x - r * 0.35, tip[1] - r, z), p(x + r * 0.35, tip[1] - r, z), p(x + r * 0.35, tip[1] + r * 1.6, z), p(x - r * 0.35, tip[1] + r * 1.6, z), rgb, 1f);
                sink.quad(p(x - r, tip[1] + r * 0.6, z), p(x + r, tip[1] + r * 0.6, z), p(x + r, tip[1] + r * 1.1, z), p(x - r, tip[1] + r * 1.1, z), rgb, 1f);
            }
            default -> diamond(sink, tip, head * pop, rgb);
        }
        if (pin.kind() == PinKind.SELF) {
            // A little brass ring round your own pin's head, turning.
            double a = t * 0.08, r = head * 1.8 * pop;
            for (int k = 0; k < 8; k++) {
                double a0 = a + k * Math.PI / 4, a1 = a0 + Math.PI / 4;
                double[] q0 = {x + Math.cos(a0) * r, tip[1], z + Math.sin(a0) * r}, q1 = {x + Math.cos(a1) * r, tip[1], z + Math.sin(a1) * r};
                sink.quad(q0, q1, p(q1[0], q1[1] - 0.012, q1[2]), p(q0[0], q0[1] - 0.012, q0[2]), 0xD8B050, 1f);
            }
        }
    }

    private void drawMark(MeshSink sink, double t, double pop) {
        double[] l = local(mark[0], mark[2]);
        double half = SIZE / 2 - 0.05;
        boolean off = Math.abs(l[0]) > half || Math.abs(l[1]) > half;
        double lean = 0;
        if (off) {
            // On the rim, leaning out the way to go.
            double k = half / Math.max(Math.abs(l[0]), Math.abs(l[1]));
            l = new double[]{l[0] * k, l[1] * k};
            lean = 0.12;
        }
        double len = Math.max(0.001, Math.hypot(l[0], l[1]));
        double dx = l[0] / len, dz = l[1] / len;
        double x = origin[0] + l[0], z = origin[2] + l[1], base = groundUnder(x, z, t);
        double tall = 0.3 * pop;
        double[] foot = {x, base, z}, tip = {x + dx * lean * pop, base + tall, z + dz * lean * pop};
        double w = 0.01;
        sink.quad(p(foot[0] - w, foot[1], foot[2]), p(foot[0] + w, foot[1], foot[2]), p(tip[0] + w, tip[1], tip[2]), p(tip[0] - w, tip[1], tip[2]), 0x6A4A2A, 1f);
        sink.quad(p(foot[0], foot[1], foot[2] - w), p(foot[0], foot[1], foot[2] + w), p(tip[0], tip[1], tip[2] + w), p(tip[0], tip[1], tip[2] - w), 0x6A4A2A, 1f);
        // The flag, rippling.
        double wave = Math.sin(t * 0.25) * 0.025;
        double[] f0 = tip, f1 = {tip[0], tip[1] - 0.09 * pop, tip[2]};
        double[] fx = {tip[0] + 0.13 * pop, tip[1] - 0.045 * pop + wave, tip[2] + wave};
        sink.quad(f0, fx, fx, f1, 0xC02020, 1f);
    }

    private static void cube(MeshSink sink, double[] c, double r, int rgb) {
        double x0 = c[0] - r, x1 = c[0] + r, y0 = c[1] - r, y1 = c[1] + r, z0 = c[2] - r, z1 = c[2] + r;
        int side = shade(rgb, 0.8);
        sink.quad(p(x0, y1, z0), p(x1, y1, z0), p(x1, y1, z1), p(x0, y1, z1), shade(rgb, 1.1), 1f);
        sink.quad(p(x0, y0, z0), p(x1, y0, z0), p(x1, y1, z0), p(x0, y1, z0), side, 1f);
        sink.quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1), side, 1f);
        sink.quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0), rgb, 1f);
        sink.quad(p(x1, y0, z0), p(x1, y0, z1), p(x1, y1, z1), p(x1, y1, z0), rgb, 1f);
    }

    private static void diamond(MeshSink sink, double[] c, double r, int rgb) {
        double[] top = {c[0], c[1] + r, c[2]}, bot = {c[0], c[1] - r, c[2]};
        double[][] ring = {{c[0] + r, c[1], c[2]}, {c[0], c[1], c[2] + r}, {c[0] - r, c[1], c[2]}, {c[0], c[1], c[2] - r}};
        for (int k = 0; k < 4; k++) {
            double[] a = ring[k], b = ring[(k + 1) % 4];
            sink.quad(top, a, b, top, shade(rgb, 1.1), 1f);
            sink.quad(bot, b, a, bot, shade(rgb, 0.75), 1f);
        }
    }

    /** A grain of sand off a moving column: slides, falls, rests a moment on whatever's under it, and goes. */
    private static final class Grain {
        final double[] pos, last, vel;
        final int rgb;
        int age, rest;

        Grain(double[] pos, double[] vel, int rgb) {
            this.pos = pos;
            this.last = pos.clone();
            this.vel = vel;
            this.rgb = rgb;
        }

        boolean tick(SandTable table) {
            age++;
            System.arraycopy(pos, 0, last, 0, 3);
            if (rest > 0) return --rest > 0;
            vel[1] -= 0.012;
            for (int k = 0; k < 3; k++) pos[k] += vel[k];
            double floor = table.groundUnder(pos[0], pos[2], table.age);
            if (pos[1] <= floor) {
                pos[1] = floor + 0.004;
                rest = 14;
            }
            return age < 60;
        }

        void draw(MeshSink sink, double partial) {
            double[] c = {last[0] + (pos[0] - last[0]) * partial, last[1] + (pos[1] - last[1]) * partial, last[2] + (pos[2] - last[2]) * partial};
            double r = 0.014;
            sink.quad(p(c[0] - r, c[1], c[2] - r), p(c[0] + r, c[1], c[2] - r), p(c[0] + r, c[1], c[2] + r), p(c[0] - r, c[1], c[2] + r), rgb, 1f);
            sink.quad(p(c[0] - r, c[1] - r, c[2]), p(c[0] + r, c[1] - r, c[2]), p(c[0] + r, c[1] + r, c[2]), p(c[0] - r, c[1] + r, c[2]), rgb, 1f);
        }
    }

    // --- small helpers --------------------------------------------------------------------------

    static double smooth(double x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static double[] p(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    static int shade(int rgb, double k) {
        int r = (int) clamp(((rgb >> 16) & 0xFF) * k, 0, 255), g = (int) clamp(((rgb >> 8) & 0xFF) * k, 0, 255), b = (int) clamp((rgb & 0xFF) * k, 0, 255);
        return (r << 16) | (g << 8) | b;
    }
}
