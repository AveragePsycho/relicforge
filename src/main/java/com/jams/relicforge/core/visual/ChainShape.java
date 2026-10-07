package com.jams.relicforge.core.visual;

/**
 * Hanging chains (rf96), for Chained and for tethers: a verlet rope of links that sags under its own
 * weight, goes taut when its ends pull apart, rattles when kicked, and, once snapped, falls and piles
 * on the ground. The client draws one link per segment. Ticks throughout; distances in blocks.
 */
public final class ChainShape {
    private ChainShape() {}

    /** One link's length: half of the chain texture's strip, so links line up from segment to segment. */
    public static final double LINK = 0.375;
    /** Drawn width of a link (vanilla's chain is 3 pixels; relic chains are heavier). */
    public static final double WIDTH = 0.28;
    public static final double GRAVITY = 0.04;
    public static final double DAMPING = 0.92;
    public static final int ITERATIONS = 20;
    /** A chain is drawn this much longer than the straight line it was made on, so it sags a little. */
    public static final double SAG = 1.06;
    /** Most links in one chain (long tethers get longer links instead). */
    public static final int MAX_LINKS = 64;

    /** Where a solid block is, for links to lie on. */
    public interface Solid {
        boolean at(double x, double y, double z);
    }

    /** How far the tip has shot out of its block, 0 to 1, {@code age} ticks after the chain was made. */
    public static double shoot(double age, int ticks) {
        if (ticks <= 0) return 1;
        double t = Math.max(0, Math.min(1, age / ticks));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    /**
     * Points on a ring of {@code count} around a body at height {@code y}: where a chain's loop wraps
     * it. Index i is at angle {@code 2 pi i / count + turn}.
     */
    public static double[][] loop(double cx, double y, double cz, double radius, int count, double turn) {
        double[][] out = new double[count][];
        for (int i = 0; i < count; i++) {
            double a = turn + Math.PI * 2 * i / count;
            out[i] = new double[]{cx + Math.cos(a) * radius, y, cz + Math.sin(a) * radius};
        }
        return out;
    }

    /** A rope of links between two ends. */
    public static final class Rope {
        public final int n;
        public final double[] x, y, z;
        /** Where each node was a tick ago (for drawing between ticks). */
        public final double[] px, py, pz;
        /** Rest length of one segment. */
        public final double seg;
        /** Pinned ends: the anchor (node 0) and the far end (node n-1). */
        public boolean pinStart = true, pinEnd = true;

        /** A rope laid straight from a to b, {@code length} long in all (at least the straight distance). */
        public Rope(double[] a, double[] b, double length) {
            double d = dist(a, b);
            double total = Math.max(d, length);
            int links = (int) Math.max(2, Math.min(MAX_LINKS, Math.ceil(total / LINK)));
            n = links + 1;
            seg = total / links;
            x = new double[n]; y = new double[n]; z = new double[n];
            px = new double[n]; py = new double[n]; pz = new double[n];
            for (int i = 0; i < n; i++) {
                double t = i / (double) (n - 1);
                x[i] = px[i] = a[0] + (b[0] - a[0]) * t;
                y[i] = py[i] = a[1] + (b[1] - a[1]) * t;
                z[i] = pz[i] = a[2] + (b[2] - a[2]) * t;
            }
        }

        /** Total rest length. */
        public double length() {
            return seg * (n - 1);
        }

        /** Moves node i to (px, py, pz) at once, with no speed (used to hold the shooting tip). */
        public void place(int i, double nx, double ny, double nz) {
            x[i] = px[i] = nx;
            y[i] = py[i] = ny;
            z[i] = pz[i] = nz;
        }

        /** A shove to node i (a rattle, a jolt from the creature it holds). */
        public void kick(int i, double dx, double dy, double dz) {
            if (i < 0 || i >= n) return;
            px[i] -= dx;
            py[i] -= dy;
            pz[i] -= dz;
        }

        /**
         * One tick: gravity and damping, then the links held to their length, the pinned ends on
         * {@code start} and {@code end} (either may be null when that end is free), and free nodes kept
         * out of solid blocks (they rest on the floor). {@code solid} may be null.
         */
        public void step(double[] start, double[] end, Solid solid) {
            for (int i = 0; i < n; i++) {
                double vx = (x[i] - px[i]) * DAMPING, vy = (y[i] - py[i]) * DAMPING, vz = (z[i] - pz[i]) * DAMPING;
                px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
                x[i] += vx;
                y[i] += vy - GRAVITY;
                z[i] += vz;
            }
            for (int it = 0; it < ITERATIONS; it++) {
                if (pinStart && start != null) set(0, start);
                if (pinEnd && end != null) set(n - 1, end);
                for (int i = 0; i < n - 1; i++) {
                    double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i];
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < 1e-9) continue;
                    double diff = (d - seg) / d;
                    boolean fixA = i == 0 && pinStart && start != null, fixB = i + 1 == n - 1 && pinEnd && end != null;
                    double wa = fixA ? 0 : fixB ? 1 : 0.5, wb = fixB ? 0 : fixA ? 1 : 0.5;
                    if (fixA && fixB) continue;
                    x[i] += dx * diff * wa; y[i] += dy * diff * wa; z[i] += dz * diff * wa;
                    x[i + 1] -= dx * diff * wb; y[i + 1] -= dy * diff * wb; z[i + 1] -= dz * diff * wb;
                }
            }
            if (pinStart && start != null) set(0, start);
            if (pinEnd && end != null) set(n - 1, end);
            if (solid == null) return;
            for (int i = 0; i < n; i++) {
                if ((i == 0 && pinStart && start != null) || (i == n - 1 && pinEnd && end != null)) continue;
                if (solid.at(x[i], y[i], z[i])) {
                    // Into a block: back to where it was this tick, sliding to a stop.
                    y[i] = py[i];
                    x[i] = px[i] + (x[i] - px[i]) * 0.3;
                    z[i] = pz[i] + (z[i] - pz[i]) * 0.3;
                    if (solid.at(x[i], y[i], z[i])) y[i] = Math.floor(y[i]) + 1.02;
                    px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
                }
            }
        }

        private void set(int i, double[] p) {
            x[i] = p[0];
            y[i] = p[1];
            z[i] = p[2];
        }

        /** Straight-line distance between the ends over the rest length: 1 is taut. */
        public double tension() {
            double dx = x[n - 1] - x[0], dy = y[n - 1] - y[0], dz = z[n - 1] - z[0];
            return Math.sqrt(dx * dx + dy * dy + dz * dz) / length();
        }

        /** How far the lowest node hangs below the straight line between the ends, at the middle. */
        public double sag() {
            int m = n / 2;
            double t = m / (double) (n - 1);
            double ly = y[0] + (y[n - 1] - y[0]) * t;
            return ly - y[m];
        }

        /**
         * Splits this rope at node {@code at} (0 < at < n - 1): the first half keeps nodes 0..at (pinned at
         * the start only), the second at..n-1 (its first node free, its end pinned as before).
         * Both keep their nodes' speeds, so the halves fly apart from a snap.
         */
        public Rope[] snap(int at) {
            at = Math.max(1, Math.min(n - 2, at));
            Rope head = slice(0, at), tail = slice(at, n - 1);
            head.pinStart = pinStart;
            head.pinEnd = false;
            tail.pinStart = false;
            tail.pinEnd = pinEnd;
            return new Rope[]{head, tail};
        }

        /** The first {@code keep} nodes (at least two), as a new rope pinned at the start only: a chain pulling back into its block. */
        public Rope head(int keep) {
            Rope r = slice(0, Math.max(1, Math.min(n - 1, keep - 1)));
            r.pinStart = pinStart;
            r.pinEnd = false;
            return r;
        }

        /**
         * The same chain resampled to {@code total} length (links added or taken away, as it is reeled in or
         * paid out): new nodes are laid along the old shape, so it keeps its curve; speeds are dropped.
         */
        public Rope resized(double total) {
            double[] a = {x[0], y[0], z[0]}, b = {x[n - 1], y[n - 1], z[n - 1]};
            Rope r = new Rope(a, b, total);
            double[] cum = new double[n];
            for (int i = 1; i < n; i++) cum[i] = cum[i - 1] + Math.sqrt(sq(x[i] - x[i - 1]) + sq(y[i] - y[i - 1]) + sq(z[i] - z[i - 1]));
            double span = cum[n - 1];
            int k = 0;
            for (int j = 0; j < r.n; j++) {
                double at = span * j / (r.n - 1);
                while (k < n - 2 && cum[k + 1] < at) k++;
                double seg = cum[k + 1] - cum[k], t = seg < 1e-9 ? 0 : (at - cum[k]) / seg;
                r.place(j, x[k] + (x[k + 1] - x[k]) * t, y[k] + (y[k + 1] - y[k]) * t, z[k] + (z[k + 1] - z[k]) * t);
            }
            r.pinStart = pinStart;
            r.pinEnd = pinEnd;
            return r;
        }

        /** Moves every node by (dx, dy, dz), speeds kept (a chain sinking into the ground). */
        public void shift(double dx, double dy, double dz) {
            for (int i = 0; i < n; i++) {
                x[i] += dx; y[i] += dy; z[i] += dz;
                px[i] += dx; py[i] += dy; pz[i] += dz;
            }
        }

        private Rope slice(int from, int to) {
            Rope r = new Rope(seg, to - from + 1);
            for (int i = from; i <= to; i++) {
                int k = i - from;
                r.x[k] = x[i]; r.y[k] = y[i]; r.z[k] = z[i];
                r.px[k] = px[i]; r.py[k] = py[i]; r.pz[k] = pz[i];
            }
            return r;
        }

        private Rope(double seg, int n) {
            this.n = Math.max(2, n);
            this.seg = seg;
            x = new double[this.n]; y = new double[this.n]; z = new double[this.n];
            px = new double[this.n]; py = new double[this.n]; pz = new double[this.n];
        }
    }

    static double sq(double v) {
        return v * v;
    }

    static double dist(double[] a, double[] b) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
