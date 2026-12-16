package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.gore.LimbState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Wounds cut into a Bloomed (Jams 2026-12-16: its wounds showed no chunk taken out). Its body is built of plain boxes
 * (tools/gen_infected.py), so a wound is a box-shaped hole cut out of them: every box of the piece loses what lies in
 * the hole, and the hole is lined with fungus where the body was (fibre walls, dark mould at the bottom, a cap budding
 * in a Broken one). The boxes left keep their own materials. Client only; worked out when its limbs change.
 */
final class FacsCarve {
    private FacsCarve() {}

    /** Thickness of the lining, pixels. */
    private static final double LINE = 0.4;

    /**
     * Cuts one wound into a piece, adding each changed bone's cubes to {@code cubes}.
     *
     * @param min, max the piece's outside at rest, in its root bone's frame, unpadded
     * @param face     the face struck (axis * 2, +1 for the positive side)
     */
    static void hole(List<BodyAssembly.Placed> bones, Mat4[] rest, int[] slots, int slot, int root, double[] min, double[] max,
                     int face, int stage, long seed, String bloom, Map<Integer, List<BodyPart.Cube>> cubes) {
        int axis = face / 2;
        boolean pos = (face & 1) == 1;
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        boolean broken = stage >= LimbState.BROKEN;
        Random r = new Random(seed);
        double ext = max[axis] - min[axis];
        double depth = Math.min(broken ? 3 : 1.5, ext * 0.45);
        if (depth < 0.5) return;
        double[] lo = new double[3], hi = new double[3];
        for (int a : new int[]{u, v}) {
            double w = max[a] - min[a];
            double size = Math.max(1.5, Math.min(w - 1, w * (broken ? 0.55 : 0.35)));
            double mid = (min[a] + max[a]) / 2 + (r.nextDouble() - 0.5) * Math.max(0, w - size - 1) * 0.6;
            lo[a] = mid - size / 2;
            hi[a] = mid + size / 2;
        }
        // The hole runs out past the surface, so it cuts cleanly through whatever is flush with it.
        if (pos) {
            lo[axis] = max[axis] - depth;
            hi[axis] = max[axis] + 1;
        } else {
            lo[axis] = min[axis] - 1;
            hi[axis] = min[axis] + depth;
        }
        // Cut out with room for its lining: wider, and deeper.
        double[] clo = lo.clone(), chi = hi.clone();
        clo[u] -= LINE;
        chi[u] += LINE;
        clo[v] -= LINE;
        chi[v] += LINE;
        if (pos) clo[axis] -= LINE;
        else chi[axis] += LINE;
        // The lining: (cut - hole), floor and four walls, each only where the body was.
        double surfLo = pos ? lo[axis] : min[axis], surfHi = pos ? max[axis] : hi[axis];
        List<double[][]> walls = new ArrayList<>();
        walls.add(box(axis, u, v, pos ? clo[axis] : hi[axis], pos ? lo[axis] : chi[axis], clo[u], chi[u], clo[v], chi[v]));   // floor
        walls.add(box(axis, u, v, surfLo, surfHi, clo[u], lo[u], clo[v], chi[v]));
        walls.add(box(axis, u, v, surfLo, surfHi, hi[u], chi[u], clo[v], chi[v]));
        walls.add(box(axis, u, v, surfLo, surfHi, lo[u], hi[u], clo[v], lo[v]));
        walls.add(box(axis, u, v, surfLo, surfHi, lo[u], hi[u], hi[v], chi[v]));
        String wallMat = "inf_fibre2_" + bloom, floorMat = "inf_mould2_" + bloom;

        double[] o = rest[root].origin(), rr = rest[root].rotation();
        for (int b = 0; b < bones.size(); b++) {
            BodyAssembly.Placed p = bones.get(b);
            if (slots[b] != slot || p.cubes().isEmpty() || p.role().equals("growth") || p.role().equals("sway")) continue;
            if (b != root && p.kind() != BodyAssembly.Kind.TORSO && p.kind() != BodyAssembly.Kind.HEAD) continue;
            // Only bones turned as the root is (the trunk's, at rest): the hole is a box in both frames, one moved.
            double[] br = rest[b].rotation();
            boolean same = true;
            for (int k = 0; k < 9; k++) same &= Math.abs(br[k] - rr[k]) < 1e-3;
            if (!same) continue;
            double[] ob = rest[b].origin();
            double[] d = new double[3];
            for (int j = 0; j < 3; j++) d[j] = rr[j] * (ob[0] - o[0]) + rr[3 + j] * (ob[1] - o[1]) + rr[6 + j] * (ob[2] - o[2]);
            double[] cutLo = minus(clo, d), cutHi = minus(chi, d);
            List<BodyPart.Cube> was = cubes.getOrDefault(b, p.cubes());
            List<BodyPart.Cube> now = new ArrayList<>(was.size() + 8);
            boolean changed = false;
            for (BodyPart.Cube c : was) {
                if (!overlaps(c.from(), c.to(), cutLo, cutHi) || c.mat().startsWith("inf_fibre2_") || c.mat().startsWith("inf_mould2_")) {
                    now.add(c);
                    continue;
                }
                changed = true;
                for (double[][] piece : subtract(c.from(), c.to(), cutLo, cutHi)) now.add(c.with(piece[0], piece[1], c.mat(), Map.of()));
                for (int w = 0; w < walls.size(); w++) {
                    double[][] wb = walls.get(w);
                    double[] ilo = new double[3], ihi = new double[3];
                    boolean any = true;
                    for (int j = 0; j < 3; j++) {
                        ilo[j] = Math.max(wb[0][j] - d[j], c.from()[j]);
                        ihi[j] = Math.min(wb[1][j] - d[j], c.to()[j]);
                        any &= ihi[j] - ilo[j] > 1e-4;
                    }
                    if (any) now.add(new BodyPart.Cube(ilo, ihi, w == 0 ? floorMat : wallMat, Map.of()));
                }
            }
            if (b == root && broken) {
                // A cap budding out of the bottom of it.
                double[] blo = new double[3], bhi = new double[3];
                for (int a : new int[]{u, v}) {
                    double m = (lo[a] + hi[a]) / 2;
                    blo[a] = m - 0.6;
                    bhi[a] = m + 0.6;
                }
                blo[axis] = pos ? lo[axis] : hi[axis] - 0.9;
                bhi[axis] = pos ? lo[axis] + 0.9 : hi[axis];
                now.add(new BodyPart.Cube(blo, bhi, "inf_cap2_" + bloom, Map.of("up", "inf_gill_" + bloom)));
                changed = true;
            }
            if (changed) cubes.put(b, now);
        }
    }

    private static double[][] box(int axis, int u, int v, double a0, double a1, double u0, double u1, double v0, double v1) {
        double[] lo = new double[3], hi = new double[3];
        lo[axis] = Math.min(a0, a1);
        hi[axis] = Math.max(a0, a1);
        lo[u] = u0;
        hi[u] = u1;
        lo[v] = v0;
        hi[v] = v1;
        return new double[][]{lo, hi};
    }

    private static double[] minus(double[] a, double[] d) {
        return new double[]{a[0] - d[0], a[1] - d[1], a[2] - d[2]};
    }

    static boolean overlaps(double[] alo, double[] ahi, double[] blo, double[] bhi) {
        for (int j = 0; j < 3; j++) if (ahi[j] <= blo[j] + 1e-4 || bhi[j] <= alo[j] + 1e-4) return false;
        return true;
    }

    /** What is left of box a with box b taken out of it: up to six boxes. */
    static List<double[][]> subtract(double[] alo, double[] ahi, double[] blo, double[] bhi) {
        List<double[][]> out = new ArrayList<>(6);
        double[] lo = alo.clone(), hi = ahi.clone();
        for (int j = 0; j < 3; j++) {
            if (blo[j] > lo[j] + 1e-4) {
                double[] plo = lo.clone(), phi = hi.clone();
                phi[j] = blo[j];
                out.add(new double[][]{plo, phi});
                lo[j] = blo[j];
            }
            if (bhi[j] < hi[j] - 1e-4) {
                double[] plo = lo.clone(), phi = hi.clone();
                plo[j] = bhi[j];
                out.add(new double[][]{plo, phi});
                hi[j] = bhi[j];
            }
        }
        return out;
    }
}
