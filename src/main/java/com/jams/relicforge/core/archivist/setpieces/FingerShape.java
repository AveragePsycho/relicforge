package com.jams.relicforge.core.archivist.setpieces;

import java.util.ArrayList;
import java.util.List;

/**
 * The Fingers' finger as real blocks (Jams R2A/R3A, 2026-10-18): the forefinger of a pointing hand the sky draws above
 * the build limit, carried on down into the world. It slopes from its base knuckle (just under the hand, at the build
 * limit) down to the claw gouging the ground, at a block of rise for a block along, so its back is a long ridge you
 * climb by hopping a block at a time. Its sizes are the sky's own forefinger ({@code WitnessMesh.pointHand}) at
 * {@link #SC}, so where the sky's finger stops the blocks go on at the same width.
 *
 * <p>Three phalanges, base to tip: the proximal, the middle, and the claw (tapering to a point). The thread-seams that
 * sever it sit in a row across the back of the middle joint ({@link #SEVER}); cut, everything below falls and the hand
 * pulls the stump back up. It bucks sideways on the beat (more toward the tip, the base held by the hand) and flicks
 * (the tip snaps up, pivoting at the base). Pure: the server builds it, the preview draws it, the tests walk it.
 */
public final class FingerShape {
    private FingerShape() {}

    /**
     * The sky hand's scale in Act 3: at this scale a forefinger sloped at {@link #PITCH} from the ground reaches up to
     * just over the build limit, so the hand hangs above it (where the sky draws) and the finger is the world's.
     */
    public static final double SC = 0.265;
    /** Phalanx lengths, base to tip, and their widths (the sky's 560/460/380 and 105 x 0.85 per joint). */
    public static final double PROX = 560 * SC, MID = 460 * SC, CLAW = 380 * SC;
    public static final double W_PROX = 105 * SC, W_MID = W_PROX * 0.85, W_CLAW = W_MID * 0.85;
    public static final double LENGTH = PROX + MID + CLAW;
    /**
     * Its slope (radians above the ground; no steeper than a block up for a block along, so its ridge climbs a hop at a
     * time from any side), and how much flatter than round it is (back to belly over side to side).
     */
    public static final double PITCH = Math.toRadians(45), FLAT = 0.78;
    /** How far along from the tip the severing joint is (the middle joint: claw and middle fall, the proximal stays). */
    public static final double SEVER = CLAW + MID;
    /** How many thread-seams sit across the severing joint. */
    public static final int SEAMS = 3;

    public static final int SHELL = 0, BAND = 1, CLAW_K = 2, KNUCKLE = 3, LATTICE = 4, SEAM = 5;

    /** A block of the finger: where, and what it is. */
    public record Voxel(int x, int y, int z, int kind) {}

    /**
     * Where the finger is: its base knuckle (kx, ky, kz), the way it drags (yaw, radians; the tip leads that way and
     * the base trails behind), its sideways buck at the tip (blocks, + to the drag's left) and how far its tip is
     * flicked up (radians added to its slope).
     */
    public record Pose(double kx, double ky, double kz, double yaw, double buck, double flick) {
        /** The base knuckle for a tip resting {@code sink} blocks into ground at {@code groundY}. */
        public static Pose resting(double tipX, double groundY, double tipZ, double yaw, double sink) {
            double c = Math.cos(PITCH), s = Math.sin(PITCH);
            double fx = Math.cos(yaw), fz = Math.sin(yaw);
            return new Pose(tipX - fx * LENGTH * c, groundY - sink + LENGTH * s, tipZ - fz * LENGTH * c, yaw, 0, 0);
        }

        public Pose with(double buck, double flick) {
            return new Pose(kx, ky, kz, yaw, buck, flick);
        }

        public Pose movedBy(double dx, double dz) {
            return new Pose(kx + dx, ky, kz + dz, yaw, buck, flick);
        }
    }

    /** Down the finger from base to tip, unit vector. */
    public static double[] down(Pose p) {
        double pitch = PITCH + p.flick;
        double c = Math.cos(pitch), s = Math.sin(pitch);
        return new double[] {Math.cos(p.yaw) * c, -s, Math.sin(p.yaw) * c};
    }

    /** To the drag's left, level. */
    public static double[] side(Pose p) {
        return new double[] {Math.sin(p.yaw), 0, -Math.cos(p.yaw)};
    }

    /** Out of its back (square to {@link #down} and {@link #side}, pointing up). */
    public static double[] back(Pose p) {
        double[] d = down(p), s = side(p);
        double[] b = {d[1] * s[2] - d[2] * s[1], d[2] * s[0] - d[0] * s[2], d[0] * s[1] - d[1] * s[0]};
        if (b[1] < 0) b = new double[] {-b[0], -b[1], -b[2]};
        return b;
    }

    /** The spine {@code u} blocks along from the base knuckle toward the tip (0..LENGTH). */
    public static double[] spine(Pose p, double u) {
        double[] d = down(p), s = side(p);
        double f = u / LENGTH;
        double lean = p.buck * f * f;
        return new double[] {p.kx + d[0] * u + s[0] * lean, p.ky + d[1] * u, p.kz + d[2] * u + s[2] * lean};
    }

    /** The tip (the claw's point). */
    public static double[] tip(Pose p) {
        return spine(p, LENGTH);
    }

    /** Full width {@code u} along from the base, as the sky's prisms taper (the claw down to a point); joints swell a little. */
    public static double width(double u) {
        double w;
        if (u < PROX) w = W_PROX + (W_MID - W_PROX) * (u / PROX);
        else if (u < PROX + MID) w = W_MID + (W_CLAW - W_MID) * ((u - PROX) / MID);
        else w = W_CLAW + (2 - W_CLAW) * ((u - PROX - MID) / CLAW);
        double joint = Math.min(Math.abs(u - PROX), Math.abs(u - PROX - MID));
        if (joint < 5) w += 2.2 * (1 - joint / 5);
        return Math.max(1.2, w);
    }

    /** Which phalanx {@code u} is on: 0 proximal, 1 middle, 2 claw. */
    public static int phalanx(double u) {
        return u < PROX ? 0 : u < PROX + MID ? 1 : 2;
    }

    /** Where seam {@code i} sits on the back across the severing joint (block coordinates of its top). */
    public static double[] seam(Pose p, int i) {
        double u = LENGTH - SEVER;
        double[] c = spine(p, u), b = back(p), s = side(p);
        double r = width(u) / 2;
        double across = (i - (SEAMS - 1) / 2.0) * r * 0.55;
        double up = Math.sqrt(Math.max(0, 1 - Math.pow(across / r, 2))) * r * FLAT;
        return new double[] {c[0] + s[0] * across + b[0] * up, c[1] + s[1] * across + b[1] * up, c[2] + s[2] * across + b[2] * up};
    }

    /**
     * Every block of the finger's shell from {@code from} to {@code to} along it (0..LENGTH), at or under {@code topY}
     * (the build limit: above it the sky draws). Hollow; lit lattice patches over the back, the seam row glowing.
     */
    public static List<Voxel> blocks(Pose p, double from, double to, int topY) {
        double[] d = down(p), s = side(p), b = back(p);
        double[] a0 = spine(p, from), a1 = spine(p, to);
        double pad = W_PROX / 2 + 4 + Math.abs(p.buck);
        int x0 = (int) Math.floor(Math.min(a0[0], a1[0]) - pad), x1 = (int) Math.ceil(Math.max(a0[0], a1[0]) + pad);
        int y0 = (int) Math.floor(Math.min(a0[1], a1[1]) - pad), y1 = (int) Math.min(topY, Math.ceil(Math.max(a0[1], a1[1]) + pad));
        int z0 = (int) Math.floor(Math.min(a0[2], a1[2]) - pad), z1 = (int) Math.ceil(Math.max(a0[2], a1[2]) + pad);
        int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
        if (sx <= 0 || sy <= 0 || sz <= 0) return List.of();
        byte[] grid = new byte[sx * sy * sz];
        int[] inside = new int[4096];
        int count = 0;
        // 0 outside; else 1 + the kind it would be. Only a window of each column can be inside (the finger is a tube
        // sloping down its length), so each column is scanned only that far either side of where the spine crosses it.
        double hd = Math.hypot(d[0], d[2]);
        double reach = (W_PROX / 2 + 3) / Math.max(0.2, hd) + 3;
        for (int i = 0; i < sx; i++) {
            double vx = x0 + i + 0.5;
            for (int k = 0; k < sz; k++) {
                double vz = z0 + k + 0.5;
                double h = (vx - p.kx) * d[0] / Math.max(1e-6, hd) + (vz - p.kz) * d[2] / Math.max(1e-6, hd);
                double across0 = (vx - p.kx) * s[0] + (vz - p.kz) * s[2];
                if (Math.abs(across0) > pad + 2) continue;
                double u0 = h / Math.max(1e-6, hd);
                if (u0 < from - reach * 2 || u0 > to + reach * 2) continue;
                double yc = p.ky + d[1] * u0;
                double reachHere = (width(Math.max(0, Math.min(LENGTH, u0))) / 2 + 2) / Math.max(0.2, hd) + 2;
                double reach2 = Math.min(reach, reachHere);
                int j0 = Math.max(0, (int) Math.floor(yc - reach2) - y0), j1 = Math.min(sy - 1, (int) Math.ceil(yc + reach2) - y0);
                for (int j = j0; j <= j1; j++) {
                    double vy = y0 + j + 0.5;
                    double u = (vx - p.kx) * d[0] + (vy - p.ky) * d[1] + (vz - p.kz) * d[2];
                    if (u < from || u > to) continue;
                    double f = u / LENGTH, lean = p.buck * f * f;
                    double ox = vx - (p.kx + d[0] * u + s[0] * lean), oy = vy - (p.ky + d[1] * u), oz = vz - (p.kz + d[2] * u + s[2] * lean);
                    double across = ox * s[0] + oy * s[1] + oz * s[2];
                    double up = ox * b[0] + oy * b[1] + oz * b[2];
                    double r = width(u) / 2;
                    double e = (across / r) * (across / r) + (up / (r * FLAT)) * (up / (r * FLAT));
                    if (e > 1) continue;
                    int at = (i * sy + j) * sz + k;
                    grid[at] = 1;
                    if (count == inside.length) inside = java.util.Arrays.copyOf(inside, count * 2);
                    inside[count++] = at;
                }
            }
        }
        List<Voxel> out = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            int at = inside[n];
            int k = at % sz, j = (at / sz) % sy, i = at / (sz * sy);
            boolean edge = i == 0 || j == 0 || k == 0 || i == sx - 1 || j == sy - 1 || k == sz - 1
                    || grid[((i - 1) * sy + j) * sz + k] == 0 || grid[((i + 1) * sy + j) * sz + k] == 0
                    || grid[(i * sy + j - 1) * sz + k] == 0 || grid[(i * sy + j + 1) * sz + k] == 0
                    || grid[(i * sy + j) * sz + k - 1] == 0 || grid[(i * sy + j) * sz + k + 1] == 0;
            // the top layer at the build limit isn't an edge: the finger goes on up as sky
            if (edge && j == sy - 1 && y1 == topY) {
                boolean other = (i > 0 && grid[((i - 1) * sy + j) * sz + k] == 0) || (i < sx - 1 && grid[((i + 1) * sy + j) * sz + k] == 0)
                        || (k > 0 && grid[(i * sy + j) * sz + k - 1] == 0) || (k < sz - 1 && grid[(i * sy + j) * sz + k + 1] == 0)
                        || (j > 0 && grid[(i * sy + j - 1) * sz + k] == 0);
                if (!other) continue;
            }
            if (!edge) continue;
            double vx = x0 + i + 0.5, vy = y0 + j + 0.5, vz = z0 + k + 0.5;
            double u = (vx - p.kx) * d[0] + (vy - p.ky) * d[1] + (vz - p.kz) * d[2];
            double[] c = spine(p, u);
            double ox = vx - c[0], oy = vy - c[1], oz = vz - c[2];
            out.add(new Voxel(x0 + i, y0 + j, z0 + k, kind(p, u, ox * s[0] + oy * s[1] + oz * s[2], ox * b[0] + oy * b[1] + oz * b[2], width(u) / 2)));
        }
        return out;
    }

    /** What the block {@code u} along, {@code across} and {@code up} off the spine is. */
    static int kind(Pose p, double u, double across, double up, double r) {
        double sever = LENGTH - SEVER;
        if (up > r * FLAT * 0.45 && Math.abs(u - sever) < 1.6) {
            for (int i = 0; i < SEAMS; i++) {
                double at = (i - (SEAMS - 1) / 2.0) * r * 0.55;
                if (Math.abs(across - at) < Math.max(1.5, r * 0.16)) return SEAM;
            }
        }
        if (phalanx(u) == 2 && u > LENGTH - CLAW * 0.55) return CLAW_K;
        double joint = Math.min(Math.abs(u - PROX), Math.abs(u - PROX - MID));
        if (joint < 2.5) return KNUCKLE;
        // the Blight's lattice in patches over the back, and a band of chitin edge every so often along
        if (up > 0 && lattice((int) Math.floor(u / 3), (int) Math.floor((across + r) / 3))) return LATTICE;
        if (((int) Math.floor(u)) % 9 == 0) return BAND;
        return SHELL;
    }

    static boolean lattice(int a, int b) {
        long h = a * 341873128712L + b * 132897987541L;
        h ^= h >>> 13;
        h *= 0x5DEECE66DL;
        h ^= h >>> 17;
        return (h & 7) == 0;
    }

    /** Buck at beat {@code beat}: a slow uneven sway at the tip, blocks to the left (+) or right. */
    public static double buck(long beat, double most) {
        return Math.round(most * (Math.sin(beat * 0.9) * 0.7 + 0.3 * Math.sin(beat * 2.3)));
    }
}
