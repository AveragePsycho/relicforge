package com.jams.relicforge.core.nav;

import com.jams.relicforge.core.form.MeshSink;

import java.util.ArrayList;
import java.util.List;

/**
 * Ariadne's thread (rf101): a ball of yarn rolls away from the caster along a survey's {@link Trail},
 * unspooling a thread that lies along the ground behind it, pegged down every few blocks. Where the route
 * reaches the waymark the ball ends against its stake; where it doesn't (too far, walled off) the ball stops
 * where the route gives out, so you know to follow it and cast again. When its time is up the thread is
 * reeled back in from the far end.
 */
public final class Clew {
    /** Points of route the ball rolls per tick. */
    static final double ROLL = 0.9;
    static final int REEL_TICKS = 40, PEG_EVERY = 6;
    static final double LIFT = 0.07;

    private final List<double[]> path;
    private final double[] cumulative;
    private final int life, colour;
    private final boolean arrives;
    private int age;

    /**
     * @param route  the trail's blocks to stand on, from the caster's feet
     * @param life   ticks it lies there before being reeled in
     * @param colour the thread's colour
     */
    public Clew(List<int[]> route, boolean arrives, int life, int colour) {
        List<double[]> pts = new ArrayList<>();
        for (int[] b : route) pts.add(new double[]{b[0] + 0.5, b[1] + LIFT, b[2] + 0.5});
        this.path = smooth(smooth(pts));
        this.arrives = arrives;
        this.colour = colour;
        cumulative = new double[path.size()];
        for (int k = 1; k < path.size(); k++) cumulative[k] = cumulative[k - 1] + dist(path.get(k - 1), path.get(k));
        int unroll = (int) Math.ceil(length() / ROLL);
        this.life = Math.max(life, unroll + 20) + REEL_TICKS;
    }

    public double length() {
        return cumulative.length == 0 ? 0 : cumulative[cumulative.length - 1];
    }

    public boolean arrives() {
        return arrives;
    }

    public void tick() {
        age++;
    }

    public boolean gone() {
        return age >= life;
    }

    /** How much of the thread is out (blocks along it) at time t. */
    double out(double t) {
        double rolled = Math.min(length(), t * ROLL);
        double reel = SandTable.smooth((t - (life - REEL_TICKS)) / REEL_TICKS);
        return rolled * (1 - reel);
    }

    /** The point {@code s} blocks along the thread. */
    double[] at(double s) {
        if (path.isEmpty()) return new double[3];
        if (s <= 0) return path.get(0).clone();
        for (int k = 1; k < path.size(); k++) {
            if (cumulative[k] >= s) {
                double seg = cumulative[k] - cumulative[k - 1];
                double f = seg <= 0 ? 0 : (s - cumulative[k - 1]) / seg;
                double[] a = path.get(k - 1), b = path.get(k);
                return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
            }
        }
        return path.get(path.size() - 1).clone();
    }

    public void draw(MeshSink sink, double partial) {
        if (path.size() < 2) return;
        double t = age - 1 + partial, out = out(t);
        if (out <= 0.01) return;
        double w = 0.018;
        int dark = SandTable.shade(colour, 0.7);
        double step = 0.5;
        double[] prev = at(0);
        for (double s = step; ; s += step) {
            double here = Math.min(s, out);
            double[] cur = at(here);
            // A little sag midway between pegs, so it reads as thread and not a line.
            double between = (here % (PEG_EVERY * 1.0)) / PEG_EVERY;
            cur[1] -= Math.sin(between * Math.PI) * 0.03;
            sink.quad(new double[]{prev[0] - w, prev[1], prev[2]}, new double[]{prev[0] + w, prev[1], prev[2]},
                    new double[]{cur[0] + w, cur[1], cur[2]}, new double[]{cur[0] - w, cur[1], cur[2]}, colour, 1f);
            sink.quad(new double[]{prev[0], prev[1], prev[2] - w}, new double[]{prev[0], prev[1], prev[2] + w},
                    new double[]{cur[0], cur[1], cur[2] + w}, new double[]{cur[0], cur[1], cur[2] - w}, colour, 1f);
            sink.quad(new double[]{prev[0], prev[1] - w, prev[2]}, new double[]{prev[0], prev[1] + w, prev[2]},
                    new double[]{cur[0], cur[1] + w, cur[2]}, new double[]{cur[0], cur[1] - w, cur[2]}, dark, 1f);
            prev = cur;
            if (here >= out) break;
        }
        // Pegs holding it down.
        for (double s = PEG_EVERY; s < out; s += PEG_EVERY) {
            double[] p = at(s);
            double r = 0.03;
            sink.quad(new double[]{p[0] - r, p[1] - LIFT, p[2]}, new double[]{p[0] + r, p[1] - LIFT, p[2]},
                    new double[]{p[0] + r * 0.4, p[1] + 0.12, p[2]}, new double[]{p[0] - r * 0.4, p[1] + 0.12, p[2]}, 0x7A5A36, 1f);
            sink.quad(new double[]{p[0], p[1] - LIFT, p[2] - r}, new double[]{p[0], p[1] - LIFT, p[2] + r},
                    new double[]{p[0], p[1] + 0.12, p[2] + r * 0.4}, new double[]{p[0], p[1] + 0.12, p[2] - r * 0.4}, 0x7A5A36, 1f);
        }
        // The ball at the end, shrinking as it unwinds and rolling as it goes.
        double[] end = at(out);
        double left = 1 - out / Math.max(1, length());
        double r = 0.07 + 0.09 * left;
        double spin = out / r;
        double[] c = {end[0], end[1] - LIFT + r, end[2]};
        ball(sink, c, r, spin, colour);
    }

    /** A wound ball: a few crossed bands round a core, turning as it rolls. */
    private static void ball(MeshSink sink, double[] c, double r, double spin, int rgb) {
        int n = 10;
        for (int band = 0; band < 3; band++) {
            double tilt = band * Math.PI / 3 + spin * 0.3;
            int shade = SandTable.shade(rgb, 0.8 + band * 0.12);
            for (int k = 0; k < n; k++) {
                double a0 = 2 * Math.PI * k / n + spin, a1 = 2 * Math.PI * (k + 1) / n + spin;
                double[] p0 = ring(c, r, a0, tilt), p1 = ring(c, r, a1, tilt);
                double[] q0 = ring(c, r * 0.6, a0, tilt + 0.5), q1 = ring(c, r * 0.6, a1, tilt + 0.5);
                sink.quad(p0, p1, q1, q0, shade, 1f);
            }
        }
    }

    private static double[] ring(double[] c, double r, double a, double tilt) {
        double x = Math.cos(a) * r, y = Math.sin(a) * r;
        return new double[]{c[0] + x * Math.cos(tilt), c[1] + y, c[2] + x * Math.sin(tilt)};
    }

    /** One pass of corner cutting: keeps the ends, rounds the corners of a blocky route. */
    static List<double[]> smooth(List<double[]> in) {
        if (in.size() < 3) return in;
        List<double[]> out = new ArrayList<>();
        out.add(in.get(0));
        for (int k = 0; k + 1 < in.size(); k++) {
            double[] a = in.get(k), b = in.get(k + 1);
            out.add(lerp(a, b, 0.25));
            out.add(lerp(a, b, 0.75));
        }
        out.add(in.get(in.size() - 1));
        return out;
    }

    private static double[] lerp(double[] a, double[] b, double f) {
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }
}
