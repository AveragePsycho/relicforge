package com.jams.relicforge.core.archivist.beyond;

import java.util.ArrayList;
import java.util.List;

/**
 * The Archivist reaching into the dark between (Act 2; Jams, 2026-10-17: "intervention from the archivist or agents of it
 * during the beyond the wall phase"). Whoever it has noticed (its {@link #regard}: cutting at its knots, cutting an
 * anchor, being stared at by one of its eyes, or just being out here long enough) draws one of its Blight-taken hands
 * down out of the dark. It comes down over them slowly enough to see and run from, follows them for a while, then
 * stops following and closes: whoever is still under it is crushed and flung, and the debris under it is torn away in
 * its fist. Then it draws back up into the dark.
 *
 * <p>Its timing and shape are pure, here, so the server, the renderer and the offline preview agree. The hand is built
 * as boxes in blocks, origin at the middle of its palm, palm down, fingers toward +z; the forearm goes up and back out
 * of sight.
 */
public final class Reach {
    private Reach() {}

    // ---- regard: what draws the hand -----------------------------------------------------------------------------------

    /** A hand comes for a player whose regard reaches 1. */
    public static final double REGARD_FULL = 1;
    /** Breaking one of its knots (a knot's breaker, and anyone close), cutting an anchor (everyone near it). */
    public static final double REGARD_KNOT = 0.45, REGARD_CUT = 1;
    /** An eye's stare held to the end marks a player outright. */
    public static final double REGARD_STARE = 1;
    /** Just being out here, away from the wall: a hand every few minutes for anyone who lingers. */
    public static final double REGARD_PER_SECOND = 1.0 / 240;
    /** Close to the gallery it doesn't bother; a player is noticed only this far out from the wall's foot. */
    public static final double QUIET_NEAR_WALL = 48;
    /** After a hand, a player has this long (ticks) before the next can come for them. */
    public static final int COOLDOWN = 900;

    /** A player's regard after {@code seconds} out here, from {@code now}, never over a full hand's worth. */
    public static double regard(double now, double seconds, double add) {
        return Math.max(0, Math.min(REGARD_FULL + 0.5, now + seconds * REGARD_PER_SECOND + add));
    }

    // ---- the reach, tick by tick -----------------------------------------------------------------------------------------

    /** Ticks: it comes down until DESCEND, stops following at LOCK, closes from DESCEND to STRIKE, holds, rises, gone at END. */
    public static final int LOCK = 70, DESCEND = 100, STRIKE = 108, HOLD = 130, END = 200;
    /** Its palm starts this far over its mark, and hangs this far over it before it closes. */
    public static final double START_UP = 90, HANG_UP = 13;
    /** Whoever is this close to the middle of its grasp (across, and up or down) when it closes is caught. */
    public static final double GRASP_R = 8, GRASP_UP = 7;
    /** What it does to them, and how hard it flings them. */
    public static final float DAMAGE = 12f;
    public static final double FLING = 1.6;
    /** It tears away the debris under its fist this far round, below its palm. */
    public static final double TEAR_R = 6.5;
    /** It follows its mark this fast (blocks a tick) until it stops following. */
    public static final double FOLLOW = 0.45;

    /** How far over the ground its palm is at {@code t}. */
    public static double height(double t) {
        if (t <= DESCEND) {
            double u = t / DESCEND;
            return HANG_UP + (START_UP - HANG_UP) * Math.pow(1 - u, 2.2);
        }
        if (t <= STRIKE) return HANG_UP - (HANG_UP - 3.5) * ease((t - DESCEND) / (STRIKE - DESCEND));
        if (t <= HOLD) return 3.5 + 0.4 * Math.sin((t - STRIKE) * 0.9) * Math.max(0, 1 - (t - STRIKE) / 10.0);
        double u = Math.min(1, (t - HOLD) / (END - HOLD));
        return 3.5 + (START_UP + 20) * u * u;
    }

    /** How closed its hand is at {@code t}: 0 spread wide (reaching), 1 a fist. */
    public static double close(double t) {
        if (t < DESCEND - 20) return 0.1 * Math.sin(t * 0.08);
        if (t < DESCEND) return -0.25 * (t - (DESCEND - 20)) / 20.0;
        if (t <= STRIKE) return -0.25 + 1.25 * ease((t - DESCEND) / (STRIKE - DESCEND));
        return 1;
    }

    /** Whether it still follows its mark at {@code t}. */
    public static boolean following(double t) {
        return t < LOCK;
    }

    /** Whether a point {@code dx, dy, dz} from the middle of its grasp (the ground under its palm) is caught when it closes. */
    public static boolean caught(double dx, double dy, double dz) {
        return dx * dx + dz * dz <= GRASP_R * GRASP_R && dy >= -2 && dy <= GRASP_UP;
    }

    /** Whether a block {@code dx, dy, dz} from the middle of its grasp is torn away in its fist: a bowl under the palm, ragged. */
    public static boolean torn(int dx, int dy, int dz, long seed) {
        if (dy > 3) return false;
        double r = TEAR_R * (0.82 + 0.3 * BeyondPlan.hash(seed, dx, dz));
        double down = dy < 0 ? -dy * 1.5 : 0;
        return dx * dx + dz * dz + down * down <= r * r;
    }

    static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    // ---- its shape -------------------------------------------------------------------------------------------------------

    /**
     * What a box of it is: the Blight's chitin over it, its plates' edges, the Archivist's own gold where the chitin split,
     * the Blight's lit seams, and the eyes on the back of its hand.
     */
    public enum Mat { CHITIN, EDGE, GOLD, LIT, SCLERA, IRIS, PUPIL }

    /** A box: its middle, its three unit axes, half its size along each. */
    public record Box(double[] c, double[] ax, double[] ay, double[] az, double hx, double hy, double hz, Mat mat) {}

    /** How much bigger than its drawn numbers the hand is: a palm fifteen blocks across. */
    public static final double SIZE = 1.6;

    /** The hand and forearm with its fingers {@code close} closed (see {@link #close}), {@code beat} the Blight's swell (0 to 1). */
    public static List<Box> hand(double close, double beat) {
        List<Box> out = new ArrayList<>();
        for (Box b : handDrawn(close, beat)) {
            out.add(new Box(scale(b.c(), SIZE), b.ax(), b.ay(), b.az(), b.hx() * SIZE, b.hy() * SIZE, b.hz() * SIZE, b.mat()));
        }
        return out;
    }

    private static List<Box> handDrawn(double close, double beat) {
        List<Box> out = new ArrayList<>();
        // the palm: a broad plate, gold showing at its split edges, a seam down the back
        out.add(box(0, 0, 0, 4.6, 1.3, 5.0, Mat.CHITIN));
        out.add(box(0, 1.25, -0.5, 3.6, 0.35, 3.8, Mat.EDGE));
        out.add(box(0, -0.2, 0, 4.75, 0.6, 4.6, Mat.GOLD));
        double glow = 0.12 + 0.1 * beat;
        out.add(box(0, 1.62, -0.5, 0.3, glow, 3.4, Mat.LIT));
        // eyes of the Witness opened through the chitin on the back of its hand
        eye(out, new double[] {-1.9, 1.5, 1.6}, 0.95);
        eye(out, new double[] {1.7, 1.5, 2.2}, 0.75);
        eye(out, new double[] {0.2, 1.55, -2.6}, 1.15);
        // the wrist and the forearm going up and back into the dark, ringed with lit seams
        double[] wrist = {0, 1.4, -5.2};
        double[][] arm = {wrist, {0, 9, -12}, {0, 24, -20}, {0, 44, -27}, {0, 70, -32}};
        for (int i = 0; i + 1 < arm.length; i++) {
            double r = 2.6 + 0.5 * i;
            out.add(seg(arm[i], arm[i + 1], r, Mat.CHITIN));
            out.add(seg(lerp(arm[i], arm[i + 1], 0.48), lerp(arm[i], arm[i + 1], 0.52), r + 0.15, Mat.LIT));
            out.add(seg(lerp(arm[i], arm[i + 1], 0.2), lerp(arm[i], arm[i + 1], 0.35), r + 0.1, Mat.EDGE));
        }
        // four fingers and a thumb, three joints each, the last a claw; curled down by close (up and spread below 0)
        double[] xs = {-3.45, -1.15, 1.15, 3.45};
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4;
            double[] p = thumb ? new double[] {-4.4, -0.3, -1.2} : new double[] {xs[f], -0.1, 4.6};
            double spread = thumb ? 0 : (f - 1.5) * (0.07 + Math.max(0, -close) * 0.4);
            double[] d = thumb ? norm(new double[] {-1, 0, 0.55}) : norm(new double[] {Math.sin(spread), 0, Math.cos(spread)});
            double[] lens = thumb ? new double[] {3.4, 2.8, 2.4} : f == 0 || f == 3 ? new double[] {4.0, 3.2, 2.8} : new double[] {4.6, 3.6, 3.0};
            double w = thumb ? 1.2 : 1.05;
            for (int k = 0; k < 3; k++) {
                // each joint bends down (about the finger's own side axis) by its share of the curl
                double bend = (thumb ? 0.35 : 0.18) + close * (thumb ? 0.55 : 0.62);
                double[] side = norm(cross(d, new double[] {0, 1, 0}));
                if (thumb) side = norm(cross(d, new double[] {0, 0.3, 1}));
                d = norm(rot(d, side, -bend));
                double[] q = add(p, scale(d, lens[k]));
                boolean claw = k == 2;
                out.add(seg(p, q, claw ? w * 0.55 : w, claw ? Mat.EDGE : Mat.CHITIN));
                // the knuckle: gold where the Blight's plates part over the joint
                if (!claw) out.add(seg(add(p, scale(d, lens[k] - 0.35)), add(q, scale(d, 0.25)), w * 1.08, Mat.GOLD));
                if (k == 0) out.add(seg(add(p, scale(d, 0.8)), add(p, scale(d, lens[k] - 0.9)), w * 0.25 + glow, Mat.LIT));
                p = q;
                w *= 0.82;
            }
        }
        return out;
    }

    private static void eye(List<Box> out, double[] at, double r) {
        out.add(box(at[0], at[1], at[2], r, r * 0.55, r * 0.8, Mat.SCLERA));
        out.add(box(at[0], at[1] + r * 0.08, at[2] + r * 0.05, r * 0.5, r * 0.55, r * 0.5, Mat.IRIS));
        out.add(box(at[0], at[1] + r * 0.12, at[2] + r * 0.05, r * 0.16, r * 0.56, r * 0.32, Mat.PUPIL));
    }

    // ---- the eyes it sends --------------------------------------------------------------------------------------------

    /**
     * Its eyes drift out of the dark to find players for it: at most this many round a player, one turning up each second
     * with this chance (only away from the wall). One that holds a player in its stare this long marks them.
     */
    public static final int EYES_PER_PLAYER = 2, STARE_TICKS = 100;
    public static final double EYE_CHANCE = 1.0 / 45;
    /** It sees this far, keeps between these distances from whoever it watches, and turns up this far off. */
    public static final double EYE_SIGHT = 28, EYE_NEAR = 6, EYE_FAR = 13, EYE_ARRIVE = 18;
    /** A stare broken off (line of sight lost, or hurt) drains back this fast (stare ticks a tick). */
    public static final int STARE_DRAIN = 3;

    /** How close an eye wants to hover to whoever it watches at {@code t} ticks: it swings in and out, so it can be struck. */
    public static double eyeDistance(double t, long seed) {
        double w = 0.5 + 0.5 * Math.sin(t * 0.035 + (seed & 63));
        return EYE_NEAR + (EYE_FAR - EYE_NEAR) * w;
    }

    // ---- how an eye looks ----------------------------------------------------------------------------------------------

    /**
     * An eye of the Witness at a point of its ball, {@code n} the unit way out from its middle in its own frame (looking
     * along +z): its lids (chitin) cover top and bottom, opening as it stares and shut by a {@code blink} (0 to 1); then the
     * pupil, the iris, and the white. {@code stare}: 0 to 1 how far through a stare it is (the pupil narrows).
     */
    public static Mat eyeAt(double[] n, double stare, double blink) {
        double lid = 0.42 - 0.22 * stare;
        double shut = lid + (1.05 - lid) * blink;
        // the lids meet along the eye's middle as they close: above |y| > 1 - shut they cover
        if (n[2] < 0.15 || Math.abs(n[1]) > 1 - shut) return Mat.CHITIN;
        double ax = Math.sqrt(n[0] * n[0] + n[1] * n[1]);
        double pupil = 0.2 - 0.1 * stare;
        // a slit pupil, taller than wide
        if (Math.abs(n[0]) < pupil * 0.4 && Math.abs(n[1]) < pupil * 1.8 && n[2] > 0) return Mat.PUPIL;
        if (ax < 0.44) return Mat.IRIS;
        if (ax < 0.5) return Mat.EDGE;
        return Mat.SCLERA;
    }

    // ---- small maths ---------------------------------------------------------------------------------------------------

    public static Box box(double x, double y, double z, double hx, double hy, double hz, Mat m) {
        return new Box(new double[] {x, y, z}, new double[] {1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, hx, hy, hz, m);
    }

    /** A limb from {@code a} to {@code b}, {@code r} thick. */
    public static Box seg(double[] a, double[] b, double r, Mat m) {
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        double[] az = len < 1e-6 ? new double[] {0, 1, 0} : scale(d, 1 / len);
        double[] up = Math.abs(az[1]) > 0.95 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] ax = norm(cross(up, az));
        double[] ay = cross(az, ax);
        return new Box(new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2}, ax, ay, az, r, r, len / 2, m);
    }

    /** {@code v} turned by {@code a} radians about the unit axis {@code k}. */
    static double[] rot(double[] v, double[] k, double a) {
        double c = Math.cos(a), s = Math.sin(a), dot = v[0] * k[0] + v[1] * k[1] + v[2] * k[2];
        double[] kv = cross(k, v);
        return new double[] {v[0] * c + kv[0] * s + k[0] * dot * (1 - c), v[1] * c + kv[1] * s + k[1] * dot * (1 - c),
                v[2] * c + kv[2] * s + k[2] * dot * (1 - c)};
    }

    static double[] lerp(double[] a, double[] b, double t) {
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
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
