package com.jams.relicforge.core.backrooms.boss;

/**
 * Where the Leviathan's links are (Abyss step 5): one point per link's middle, the first its head end, each held at its
 * own gap from the one before it. The head goes where it swims; every link after it is drawn along behind, so the body
 * follows the path its head took and a turn runs down it like a wave. Both sides keep one: the server's places the
 * hitboxes, the client's (fed the head's smoothed position) the links it draws, and they agree because they follow the
 * same head the same way.
 */
public final class LeviathanChain {
    private final double[] x, y, z;
    private final double[] gap;

    public LeviathanChain(double[] gaps) {
        int n = gaps.length + 1;
        x = new double[n];
        y = new double[n];
        z = new double[n];
        gap = gaps.clone();
    }

    public int size() {
        return x.length;
    }

    public double x(int i) {
        return x[i];
    }

    public double y(int i) {
        return y[i];
    }

    public double z(int i) {
        return z[i];
    }

    public double gap(int i) {
        return gap[i];
    }

    /** Its whole length, head to tail, blocks. */
    public double length() {
        double l = 0;
        for (double g : gap) l += g;
        return l;
    }

    /** Laid out straight behind a head at (hx, hy, hz) swimming along (dx, dy, dz). */
    public void lay(double hx, double hy, double hz, double dx, double dy, double dz) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) {
            dx = 0;
            dy = 0;
            dz = 1;
            len = 1;
        }
        dx /= len;
        dy /= len;
        dz /= len;
        x[0] = hx;
        y[0] = hy;
        z[0] = hz;
        for (int i = 1; i < x.length; i++) {
            x[i] = x[i - 1] - dx * gap[i - 1];
            y[i] = y[i - 1] - dy * gap[i - 1];
            z[i] = z[i - 1] - dz * gap[i - 1];
        }
    }

    /** The head moves to (hx, hy, hz); each link after it is drawn along to its gap from the one before. */
    public void follow(double hx, double hy, double hz) {
        x[0] = hx;
        y[0] = hy;
        z[0] = hz;
        for (int i = 1; i < x.length; i++) {
            double dx = x[i] - x[i - 1], dy = y[i] - y[i - 1], dz = z[i] - z[i - 1];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-9) {
                // (On top of the one before: it trails straight back the way the chain was lying.)
                dx = 0;
                dy = 0;
                dz = 1;
                d = 1;
            }
            double k = gap[i - 1] / d;
            x[i] = x[i - 1] + dx * k;
            y[i] = y[i - 1] + dy * k;
            z[i] = z[i - 1] + dz * k;
        }
    }

    /** All of it moved by (dx, dy, dz) as one (round the loop, or out of sight to somewhere else). */
    public void shift(double dx, double dy, double dz) {
        for (int i = 0; i < x.length; i++) {
            x[i] += dx;
            y[i] += dy;
            z[i] += dz;
        }
    }

    /** Which way link {@code i} faces (towards its head end), as a unit vector. */
    public double[] facing(int i) {
        int a = i == 0 ? 0 : i - 1, b = i == 0 ? 1 : i;
        if (x.length < 2) return new double[] {0, 0, -1};
        double dx = x[a] - x[b], dy = y[a] - y[b], dz = z[a] - z[b];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return d < 1e-9 ? new double[] {0, 0, -1} : new double[] {dx / d, dy / d, dz / d};
    }

    /** Its lowest and highest link middles (y). */
    public double[] span() {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double v : y) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return new double[] {lo, hi};
    }

    /** As a flat array x0, y0, z0, x1, ... (for its spawn packet). */
    public double[] save() {
        double[] out = new double[x.length * 3];
        for (int i = 0; i < x.length; i++) {
            out[i * 3] = x[i];
            out[i * 3 + 1] = y[i];
            out[i * 3 + 2] = z[i];
        }
        return out;
    }

    /** Back from {@link #save}; false (and nothing changed) if it doesn't fit. */
    public boolean load(double[] in) {
        if (in == null || in.length != x.length * 3) return false;
        for (int i = 0; i < x.length; i++) {
            x[i] = in[i * 3];
            y[i] = in[i * 3 + 1];
            z[i] = in[i * 3 + 2];
        }
        return true;
    }
}
