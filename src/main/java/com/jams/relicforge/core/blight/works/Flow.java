package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.core.blight.works.Tender.box;
import static com.jams.relicforge.core.blight.works.Tender.v;

/**
 * A pulse along a conduit (rf216; part 4, the Works, step 5; project file blight/blight-works-design.md section 3):
 * a collar of the Hive's light sliding along the pipe in the way its matter flows, now and then with a block carried
 * through in it. Where it is along its path, and its body.
 */
public final class Flow {
    private Flow() {}

    /**
     * Where a pulse is {@code s} cells along a path of cell centres ({@code xs}, {@code ys}, {@code zs}): between the
     * cell it has reached and the next. Past the end, at the last.
     */
    public static double[] at(int[] xs, int[] ys, int[] zs, double s) {
        int n = xs.length;
        if (n == 0) return v(0, 0, 0);
        double k = Math.max(0, Math.min(n - 1, s));
        int i = (int) Math.floor(k), j = Math.min(n - 1, i + 1);
        double f = k - i;
        return v(xs[i] + (xs[j] - xs[i]) * f + 0.5, ys[i] + (ys[j] - ys[i]) * f + 0.5, zs[i] + (zs[j] - zs[i]) * f + 0.5);
    }

    /** The way it is heading at {@code s}: a unit step along one axis (+x if the path is one cell). */
    public static double[] heading(int[] xs, int[] ys, int[] zs, double s) {
        int n = xs.length;
        if (n < 2) return v(1, 0, 0);
        int i = (int) Math.floor(Math.max(0, Math.min(n - 2, s)));
        return v(xs[i + 1] - xs[i], ys[i + 1] - ys[i], zs[i + 1] - zs[i]);
    }

    /**
     * Its body, centred on the origin, heading along {@code dir}: a square collar of light round the pipe (wider than
     * it, so it shows), a dark rim behind it, swelling a little on the beat ({@code beat}, 0 to 1).
     */
    public static List<Tender.Box> body(double[] dir, double beat) {
        List<Tender.Box> out = new ArrayList<>();
        double swell = 1 + 0.12 * Math.max(0, Math.cos(beat * 2 * Math.PI));
        // The collar's axes: along the heading, and two across it.
        double[] a = dir, b = Math.abs(dir[1]) > 0.5 ? v(1, 0, 0) : v(0, 1, 0);
        double[] c = v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
        double w = 0.3 * swell, t = 0.035;
        for (int side = 0; side < 4; side++) {
            double[] across = side < 2 ? b : c, along = side < 2 ? c : b;
            double sign = side % 2 == 0 ? 1 : -1;
            double[] mid = v(across[0] * w * sign, across[1] * w * sign, across[2] * w * sign);
            out.add(new Tender.Box(mid, along, across, a, w, t, 0.07, Tender.Mat.LIT));
            double[] back = v(mid[0] - a[0] * 0.1, mid[1] - a[1] * 0.1, mid[2] - a[2] * 0.1);
            out.add(new Tender.Box(back, along, across, a, w + 0.02, t + 0.01, 0.03, Tender.Mat.DARK));
        }
        out.add(box(v(0, 0, 0), 0, 0.12 * swell, 0.12 * swell, 0.12 * swell, Tender.Mat.LIT));
        return out;
    }
}
