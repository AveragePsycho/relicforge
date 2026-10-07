package com.jams.relicforge.core.form;

import java.util.Random;

/**
 * The body of one caster in an intangible form, simulated on the client tick by tick (rf86): cloth,
 * puffs, arcs or tablets that follow the {@link BodyFrame} with weight and lag, and react to blows
 * passing through them. One per caster in a form. Pure Java so the offline previews run the same code.
 */
public abstract class FormBody {
    protected final Random random;
    /** Body colours: main, second and highlight (from the relic's palette). */
    protected final int primary, secondary, highlight;
    /** Ticks simulated so far. */
    protected int age;
    /** 0 to 1 while the form gathers on entering, 1 after. */
    protected double presence;
    /** Set once the form is leaving: it comes apart over {@link #FADE_TICKS}. */
    protected int leaving = -1;

    public static final int GATHER_TICKS = 8;
    public static final int FADE_TICKS = 10;

    protected FormBody(long seed, int primary, int secondary, int highlight) {
        this.random = new Random(seed);
        this.primary = primary;
        this.secondary = secondary;
        this.highlight = highlight;
    }

    /** The body for {@code form}; {@code element} (the relic's first) flavours it, such as smoke for fire. */
    public static FormBody of(VeilForm form, String element, long seed, int primary, int secondary, int highlight) {
        return switch (form) {
            case SHADE -> new ShadeCloth(seed, primary, secondary, highlight);
            case GASEOUS -> new GasCloud(seed, primary, secondary, highlight, element);
            case LIGHTNING -> new ArcBody(seed, primary, secondary, highlight);
            case THOUGHT -> new RuneTablets(seed, primary, secondary, highlight);
        };
    }

    /** Advances one tick with the body where it is now. */
    public final void tick(BodyFrame body, FormWorld world) {
        age++;
        if (leaving >= 0) leaving++;
        presence = leaving >= 0 ? Math.max(0, 1 - leaving / (double) FADE_TICKS) : Math.min(1, age / (double) GATHER_TICKS);
        step(body, world);
    }

    protected abstract void step(BodyFrame body, FormWorld world);

    /** Draws the body, {@code partial} of the way from the last tick to this one. */
    public abstract void draw(MeshSink sink, double partial);

    /** A blow passed through at {@code at}: the form gives way around it. */
    public abstract void impulse(double[] at, double strength);

    /** Starts coming apart; {@link #gone()} once it has. */
    public void leave() {
        if (leaving < 0) leaving = 0;
    }

    public boolean leavingNow() {
        return leaving >= 0;
    }

    public boolean gone() {
        return leaving >= FADE_TICKS;
    }

    /** How whole the form looks, 0 to 1. */
    public double presence() {
        return presence;
    }

    // --- small vector helpers ------------------------------------------------------------------

    protected static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    protected static double[] add(double[] a, double[] b) {
        return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]);
    }

    protected static double[] sub(double[] a, double[] b) {
        return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
    }

    protected static double[] scale(double[] a, double s) {
        return v(a[0] * s, a[1] * s, a[2] * s);
    }

    protected static double[] lerp(double[] a, double[] b, double t) {
        return v(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t);
    }

    protected static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    protected static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    protected static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    protected static double[] norm(double[] a) {
        double l = len(a);
        return l < 1e-9 ? v(0, 1, 0) : scale(a, 1 / l);
    }

    protected static double dist2(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    /** Mixes two colours, {@code t} of the way to {@code b}. */
    protected static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return r << 16 | g << 8 | bl;
    }

    /** Darkens a colour to {@code k} of its brightness. */
    protected static int shade(int rgb, double k) {
        return mix(0, rgb, k);
    }

    /** Pushes a point that ended up inside a block back out: onto the block's top if there's room, else back where it was. */
    protected static void unstick(FormWorld world, double[] p, double[] was) {
        if (!world.solid(p[0], p[1], p[2])) return;
        double top = Math.floor(p[1]) + 1.02;
        if (!world.solid(p[0], top, p[2]) && top - p[1] < 0.6) {
            p[1] = top;
            return;
        }
        p[0] = was[0];
        p[1] = was[1];
        p[2] = was[2];
    }
}
