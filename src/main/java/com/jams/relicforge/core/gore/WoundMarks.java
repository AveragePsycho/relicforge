package com.jams.relicforge.core.gore;

import java.util.List;
import java.util.Random;

/**
 * What a wound looks like on one box of a body (design: art direction, wounds by family x stage; mockups 02/03/06).
 * Pure geometry: small blocky marks in the box's own pixel space, each with a {@link Mat}, laid on the face the blow
 * came from; renderers map the materials to their own look (vanilla: flat colours on white; Facsimiles: their atlas
 * materials). Marks sit just outside the surface or poke out of it; nothing is cut away, which keeps it cheap and
 * blocky. A gone limb gets a {@link #stump}: a short raw end at the joint with its bone core showing.
 *
 * Faces: 0 -X, 1 +X, 2 -Y, 3 +Y, 4 -Z, 5 +Z.
 */
public final class WoundMarks {
    private WoundMarks() {}

    public enum Mat { SKIN, FLESH, DARK, BONE, CHAR, ICE, ROT, SPROUT, GLOW, SHAFT, METAL }

    /**
     * One box: {@code mat} on every face, except face {@code face} (-1 none) which takes {@code faceMat}. A stump's stub
     * is SKIN with its cut face raw: a renderer that keeps the creature's own limb, shortened, draws only that face.
     */
    public record Mark(double[] min, double[] max, Mat mat, int face, Mat faceMat) {
        public Mark(double[] min, double[] max, Mat mat) {
            this(min, max, mat, -1, mat);
        }
    }

    /** How far a flat mark sits off the surface (so it never fights the skin for depth). */
    // (0.04 px flickered at a distance between stacked patches: Jams playtest 2026-12-10.)
    static final double LIFT = 0.1;

    /**
     * Marks for a limb at {@code stage} (HURT or BROKEN) from {@code family} on face {@code face} of the box
     * {@code min}..{@code max}. {@code inner}: the box is a trunk (a Broken corroded trunk shows its ribs).
     */
    public static void wound(double[] min, double[] max, int face, int stage, WoundFamily family, boolean inner, long seed, List<Mark> out) {
        if (stage < LimbState.HURT || stage > LimbState.BROKEN || family == null || !family.wounds()) return;
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + face * 31L + stage);
        boolean broken = stage == LimbState.BROKEN;
        Face f = new Face(min, max, face);
        switch (family) {
            case CUT -> {
                int n = broken ? 2 : 1;
                for (int i = 0; i < n; i++) {
                    double v = f.v0 + f.vLen * (0.25 + 0.5 * r.nextDouble());
                    double len = f.uLen * (0.5 + 0.3 * r.nextDouble()), u = f.u0 + (f.uLen - len) * r.nextDouble();
                    out.add(f.patch(u, v - 0.4, len, 0.8, LIFT, Mat.FLESH));
                    out.add(f.patch(u + 0.3, v - 0.15, len - 0.6, 0.3, LIFT * 2, Mat.DARK));
                }
                if (broken) out.add(f.patch(f.u0 + f.uLen * 0.45, f.v0 + f.vLen * 0.45, 0.8, 0.8, LIFT * 3, Mat.BONE));
            }
            case CRUSH -> {
                for (int i = 0; i < (broken ? 3 : 2); i++) out.add(f.patch(f.ru(r, 1.6), f.rv(r, 1.6), 1.6, 1.6, LIFT, Mat.DARK));
                if (broken) {
                    out.add(f.patch(f.ru(r, 2), f.rv(r, 2), 2, 2, LIFT * 2, Mat.FLESH));
                    out.add(f.patch(f.u0 + f.uLen * 0.5 - 0.3, f.v0 + f.vLen * 0.5 - 0.3, 0.6, 0.6, 1.4, Mat.BONE));
                }
            }
            case PIERCE -> {
                for (int i = 0; i < (broken ? 2 : 1); i++) {
                    double u = f.ru(r, 1.6), v = f.rv(r, 1.6);
                    out.add(f.patch(u, v, 1.6, 1.6, LIFT, Mat.FLESH));
                    out.add(f.patch(u + 0.4, v + 0.4, 0.8, 0.8, LIFT * 2, Mat.DARK));
                    if (i == 0) out.add(f.patch(u + 0.6, v + 0.6, 0.4, 0.4, 3, Mat.SHAFT));
                }
            }
            case BURN, BLAST -> {
                for (int i = 0; i < (broken ? 4 : 2); i++) {
                    double w = Math.min(f.uLen, 1.5 + r.nextDouble() * 1.5), h = Math.min(f.vLen, 1 + r.nextDouble() * 1.5);
                    out.add(f.patch(f.ru(r, w), f.rv(r, h), w, h, LIFT, Mat.CHAR));
                }
                if (broken) {
                    out.add(f.patch(f.ru(r, 1.2), f.rv(r, 0.4), 1.2, 0.4, LIFT * 2, Mat.FLESH));
                    if (family == WoundFamily.BLAST) out.add(f.patch(f.ru(r, 0.6), f.rv(r, 0.6), 0.6, 0.6, 1.2, Mat.BONE));
                }
            }
            case FREEZE -> {
                for (int i = 0; i < (broken ? 4 : 2); i++) {
                    double w = 1 + r.nextDouble(), h = 1 + r.nextDouble();
                    out.add(f.patch(f.ru(r, w), f.rv(r, h), w, h, broken && i < 2 ? 1 + r.nextDouble() : 0.4, Mat.ICE));
                }
            }
            case SHOCK -> {
                // A branching scar: short zigzag runs down the face.
                double u = f.u0 + f.uLen * (0.3 + 0.4 * r.nextDouble()), v = f.v0 + 0.3;
                int steps = broken ? 6 : 4;
                for (int i = 0; i < steps && v < f.v0 + f.vLen - 0.5; i++) {
                    double du = (r.nextBoolean() ? 1 : -1) * (0.4 + 0.6 * r.nextDouble());
                    double nu = Math.max(f.u0, Math.min(f.u0 + f.uLen - 0.4, u + du));
                    out.add(f.patch(Math.min(u, nu), v, Math.abs(nu - u) + 0.4, 0.4, LIFT, Mat.DARK));
                    v += 0.9;
                    u = nu;
                }
                if (broken) out.add(f.patch(f.ru(r, 1.4), f.rv(r, 1.4), 1.4, 1.4, LIFT * 2, Mat.CHAR));
            }
            case CORRODE -> {
                for (int i = 0; i < (broken ? 2 : 3); i++) out.add(f.patch(f.ru(r, 1.2), f.rv(r, 1.2), 1.2, 1.2, LIFT, Mat.ROT));
                if (broken) {
                    // Eaten through: a raw hole, and what's inside it (ribs on a trunk, bone down a limb).
                    double w = f.uLen * 0.7, h = f.vLen * 0.6, u = f.u0 + (f.uLen - w) / 2, v = f.v0 + (f.vLen - h) / 2;
                    out.add(f.patch(u, v, w, h, LIFT * 2, Mat.FLESH));
                    out.add(f.patch(u + 0.5, v + 0.5, w - 1, h - 1, LIFT * 3, Mat.DARK));
                    if (inner) {
                        for (double rv = v + 1; rv < v + h - 0.6; rv += 2) out.add(f.patch(u + 0.3, rv, w - 0.6, 0.7, LIFT * 5, Mat.BONE));
                    } else {
                        out.add(f.patch(u + w * 0.35, v + 0.3, w * 0.3, h - 0.6, LIFT * 5, Mat.BONE));
                    }
                }
            }
            case VOID -> {
                double w = f.uLen * 0.6, h = f.vLen * 0.4;
                out.add(f.patch(f.ru(r, w), f.rv(r, h), w, h, LIFT, Mat.DARK));
            }
            case SPATIAL -> out.add(f.patch(f.u0, f.v0 + f.vLen * (0.3 + 0.4 * r.nextDouble()), f.uLen, 0.4, LIFT, Mat.FLESH));
            case VERDANT -> {
                for (int i = 0; i < (broken ? 5 : 3); i++) out.add(f.patch(f.ru(r, 0.6), f.rv(r, 0.6), 0.6, 0.6, 0.8 + r.nextDouble() * 1.4, Mat.SPROUT));
            }
            case BLEED -> {
                for (int i = 0; i < (broken ? 3 : 2); i++) {
                    double u = f.ru(r, 0.8), v = f.rv(r, 2);
                    out.add(f.patch(u - 0.4, v, 1.6, 1.2, LIFT, Mat.FLESH));
                    out.add(f.patch(u, v + 1.2, 0.5, Math.min(2.5, f.v0 + f.vLen - v - 1.2), LIFT, Mat.FLESH));
                }
            }
            default -> {
            }
        }
    }

    /**
     * The raw end left when a limb comes off: the box cut {@code length} pixels from its joint end ({@code axis}, at
     * its min end if {@code jointAtMin}), the cut face showing flesh round a bone core that pokes out a little, and a
     * ragged bit or two. Burnt ends are charred, frozen ones iced over, skeletons bone throughout (Jams Q18).
     */
    /** How far (pixels) a drawn surface stays off any other it lies along: less than this flickers at a distance. */
    public static final double STUMP_LIFT = 0.15;

    public static void stump(double[] min, double[] max, int axis, boolean jointAtMin, double length, WoundFamily family,
                             GoreFluid fluid, long seed, List<Mark> out) {
        Random r = new Random(seed * 0x2545F4914F6CDD1DL + axis);
        double len = Math.min(length, max[axis] - min[axis]);
        double[] a = min.clone(), b = max.clone();
        if (jointAtMin) b[axis] = min[axis] + len;
        else a[axis] = max[axis] - len;
        Mat end = family == WoundFamily.BURN || family == WoundFamily.SHOCK ? Mat.CHAR : family == WoundFamily.FREEZE ? Mat.ICE
                : fluid == GoreFluid.DUST ? Mat.BONE : family == WoundFamily.CORRODE ? Mat.ROT : Mat.FLESH;
        // The stub itself: skin round it, the cut face raw, lifted STUMP_LIFT off the part's own end so the two never fight
        // for the same depth (Jams playtest 2026-12-10: flicker on severed limbs).
        double[] fa = a.clone(), fb = b.clone();
        // ...and its joint end sunk the same into what it hangs from (a head's stump stood on the trunk's top face).
        if (jointAtMin) {
            fb[axis] += STUMP_LIFT;
            fa[axis] -= STUMP_LIFT;
        } else {
            fa[axis] -= STUMP_LIFT;
            fb[axis] += STUMP_LIFT;
        }
        out.add(new Mark(fa, fb, Mat.SKIN, axis * 2 + (jointAtMin ? 1 : 0), end));
        // The bone core, poking past the cut.
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double cu = (a[u] + b[u]) / 2, cv = (a[v] + b[v]) / 2;
        double hu = Math.max(0.35, (b[u] - a[u]) * 0.2), hv = Math.max(0.35, (b[v] - a[v]) * 0.2);
        double[] c0 = new double[3], c1 = new double[3];
        c0[u] = cu - hu;
        c1[u] = cu + hu;
        c0[v] = cv - hv;
        c1[v] = cv + hv;
        double poke = fluid == GoreFluid.DUST ? 1.2 : 0.7;
        if (jointAtMin) {
            c0[axis] = a[axis] + STUMP_LIFT;
            c1[axis] = b[axis] + poke;
        } else {
            c0[axis] = a[axis] - poke;
            c1[axis] = b[axis] - STUMP_LIFT;
        }
        out.add(new Mark(c0, c1, Mat.BONE));
        // Ragged bits on the rim.
        if (end == Mat.FLESH || end == Mat.ROT) {
            for (int i = 0; i < 2; i++) {
                double[] g0 = new double[3], g1 = new double[3];
                boolean onU = r.nextBoolean();
                int k = onU ? u : v, o = onU ? v : u;
                // (Kept STUMP_LIFT inside the stub's sides: flush with them they flickered against the skin.)
                double side = r.nextBoolean() ? a[k] + STUMP_LIFT : b[k] - 0.6 - STUMP_LIFT;
                g0[k] = side;
                g1[k] = side + 0.6;
                double at = a[o] + (b[o] - a[o] - 0.8) * r.nextDouble();
                g0[o] = at;
                g1[o] = at + 0.8;
                double stick = 0.4 + 0.6 * r.nextDouble();
                if (jointAtMin) {
                    g0[axis] = b[axis] - 0.2;
                    g1[axis] = b[axis] + stick;
                } else {
                    g0[axis] = a[axis] - stick;
                    g1[axis] = a[axis] + 0.2;
                }
                out.add(new Mark(g0, g1, end));
            }
        }
    }

    /** One face of a box as a u/v rectangle with its outward axis. */
    static final class Face {
        final int axis, u, v;
        final boolean positive;
        final double at, u0, uLen, v0, vLen;

        Face(double[] min, double[] max, int face) {
            axis = face / 2;
            positive = (face & 1) == 1;
            u = axis == 0 ? 2 : 0;
            v = axis == 1 ? 2 : 1;
            at = positive ? max[axis] : min[axis];
            u0 = min[u];
            uLen = max[u] - min[u];
            v0 = min[v];
            vLen = max[v] - min[v];
        }

        double ru(Random r, double w) {
            return u0 + Math.max(0, uLen - w) * r.nextDouble();
        }

        double rv(Random r, double h) {
            return v0 + Math.max(0, vLen - h) * r.nextDouble();
        }

        /** A mark of {@code w} by {@code h} at (pu, pv) on the face, standing {@code out} pixels off it (clipped to the face). */
        Mark patch(double pu, double pv, double w, double h, double out, Mat mat) {
            double a0 = Math.max(u0, pu), a1 = Math.min(u0 + uLen, pu + Math.max(0.2, w));
            double b0 = Math.max(v0, pv), b1 = Math.min(v0 + vLen, pv + Math.max(0.2, h));
            double[] lo = new double[3], hi = new double[3];
            lo[u] = a0;
            hi[u] = Math.max(a0 + 0.1, a1);
            lo[v] = b0;
            hi[v] = Math.max(b0 + 0.1, b1);
            if (positive) {
                lo[axis] = at - 0.01;
                hi[axis] = at + out;
            } else {
                lo[axis] = at - out;
                hi[axis] = at + 0.01;
            }
            return new Mark(lo, hi, mat);
        }
    }
}
