package com.jams.relicforge.core.archivist.beyond;

import java.util.ArrayList;
import java.util.List;

/**
 * A thread-tender's body (Act 2): the Blight's menders of the threads, in the Constructs' grammar (black chitin plates,
 * a lit seam, legs on planted feet, rf327). A flat hexagonal carapace slung between six legs that grip the thread, two
 * spinnerets under its front that glow while it mends. Built as boxes in blocks: origin between its feet, y up,
 * facing +z.
 *
 * <p>The legs walk an alternating tripod: a foot on the ground slides back under the body exactly as far as the body
 * goes forward ({@code walked} is in blocks), so it stays put on the thread, then lifts and swings forward.
 */
public final class TenderBody {
    private TenderBody() {}

    public enum Mat { DARK, MID, LIT }

    /** A box: its middle, its three unit axes, half its size along each. */
    public record Box(double[] c, double[] ax, double[] ay, double[] az, double hx, double hy, double hz, Mat mat) {}

    /** One full cycle of a leg, in blocks walked: down for the first half (sliding back half this far), then swung forward. */
    public static final double STRIDE = 0.9;
    /** Hips this high, this far out, at these places along the body; feet rest this far out. */
    static final double HIP_Y = 0.55, HIP_X = 0.42, FOOT_X = 1.05;
    static final double[] ROW = {0.42, 0.0, -0.42};

    /**
     * The body at a moment. {@code walked}: blocks walked so far; {@code moving}: 0 standing to 1 striding;
     * {@code beat}: the Blight's swell, 0 to 1; {@code mend}: 0 to 1 how hard it is working its spinnerets.
     */
    public static List<Box> body(double walked, double moving, double beat, double mend) {
        List<Box> out = new ArrayList<>();
        double bob = 0.03 * moving * Math.abs(Math.sin(walked / STRIDE * 2 * Math.PI));
        double y = HIP_Y + 0.08 + bob - 0.12 * mend;
        // the carapace: three plates, the middle one widest, with a lit seam between them
        out.add(box(0, y, 0.0, 0.48, 0.13, 0.36, Mat.DARK));
        out.add(box(0, y + 0.02, 0.48, 0.34, 0.11, 0.16, Mat.MID));
        out.add(box(0, y + 0.02, -0.46, 0.36, 0.11, 0.18, Mat.MID));
        double glow = 0.025 + 0.02 * beat;
        out.add(box(0, y + 0.12, 0.3, 0.3, glow, 0.03, Mat.LIT));
        out.add(box(0, y + 0.12, -0.27, 0.3, glow, 0.03, Mat.LIT));
        // its crown: a short radial of spines on its back, as every Blight thing has
        for (int k = 0; k < 5; k++) {
            double a = -Math.PI / 2 + (k - 2) * 0.45;
            double[] dir = norm(new double[] {Math.cos(a) * 0.5, 1, Math.sin(a) * 0.25 - 0.2});
            out.add(seg(new double[] {0, y + 0.12, -0.05}, add(new double[] {0, y + 0.12, -0.05}, scale(dir, 0.32)), 0.035, Mat.MID));
        }
        // spinnerets under the front, lit while mending
        double s = 0.04 + 0.05 * mend * (0.6 + 0.4 * beat);
        out.add(seg(new double[] {-0.12, y - 0.1, 0.5}, new double[] {-0.1, y - 0.34 - 0.1 * mend, 0.72}, s, mend > 0 ? Mat.LIT : Mat.MID));
        out.add(seg(new double[] {0.12, y - 0.1, 0.5}, new double[] {0.1, y - 0.34 - 0.1 * mend, 0.72}, s, mend > 0 ? Mat.LIT : Mat.MID));
        for (int side = -1; side <= 1; side += 2) {
            for (int row = 0; row < 3; row++) {
                int leg = (side < 0 ? 0 : 3) + row;
                double[] hip = {side * HIP_X, y - 0.02, ROW[row] * 1.1};
                double[] foot = foot(leg, walked, moving, mend);
                double[] knee = knee(hip, foot, side);
                out.add(seg(hip, knee, 0.065, Mat.DARK));
                out.add(seg(knee, foot, 0.05, Mat.MID));
                out.add(box(knee[0], knee[1], knee[2], 0.07, 0.07, 0.07, Mat.LIT));
            }
        }
        return out;
    }

    /** Which half of the tripod a leg is in: left front, left back and right middle step together. */
    static double offset(int leg) {
        return switch (leg) {
            case 0, 2, 4 -> 0;
            default -> 0.5;
        };
    }

    /** Where foot {@code leg} is (0 to 2 down the left side front to back, 3 to 5 the right), in the body's frame. */
    public static double[] foot(int leg, double walked, double moving, double mend) {
        int side = leg < 3 ? -1 : 1, row = leg % 3;
        double rest = ROW[row] * 1.35;
        double p = walked / STRIDE + offset(leg);
        p -= Math.floor(p);
        double along, lift;
        if (p < 0.5) {
            // down: slides back as the body goes on
            along = STRIDE / 4 - p * STRIDE;
            lift = 0;
        } else {
            double q = (p - 0.5) / 0.5;
            along = -STRIDE / 4 + q * STRIDE / 2;
            lift = 0.28 * Math.sin(q * Math.PI);
        }
        double z = rest + along * moving, y = lift * moving;
        // mending, its front pair reach in and work
        if (row == 0 && mend > 0) {
            z += 0.35 * mend;
            y += 0.35 * mend;
        }
        return new double[] {side * FOOT_X, y, z};
    }

    /** The knee: up and out from halfway between hip and foot. */
    static double[] knee(double[] hip, double[] foot, int side) {
        return new double[] {(hip[0] + foot[0]) / 2 + side * 0.18, Math.max(hip[1], foot[1]) + 0.32, (hip[2] + foot[2]) / 2};
    }

    static Box box(double x, double y, double z, double hx, double hy, double hz, Mat m) {
        return new Box(new double[] {x, y, z}, new double[] {1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, hx, hy, hz, m);
    }

    /** A limb from {@code a} to {@code b}, {@code r} thick. */
    static Box seg(double[] a, double[] b, double r, Mat m) {
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        double[] az = len < 1e-6 ? new double[] {0, 1, 0} : scale(d, 1 / len);
        double[] up = Math.abs(az[1]) > 0.95 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] ax = norm(cross(up, az));
        double[] ay = cross(az, ax);
        return new Box(new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2}, ax, ay, az, r, r, len / 2, m);
    }

    static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] scale(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9 ? a : scale(a, 1 / l);
    }
}
