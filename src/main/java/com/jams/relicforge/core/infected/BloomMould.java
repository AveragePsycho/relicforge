package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.facsimile.FaceUv;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The Bloomed's mould pass (horde rework R6, approved by Jams 2026-12-19): the city's particulate film laid over a body
 * at random, at bake time, nothing per frame. A seeded field in body space (rest pose) is read per 4 px cell of every
 * open skin, cloth and wear face; it rises with the stage, on the back, shoulders and scalp and round each growth's root,
 * and falls on the face and hands. Cells over the cut take one of the six film levels; equal neighbours merge into
 * rects at most 16 px a side (so a rect's UVs stay inside one 16 px mould tile, {@code inf_film_<biome>_<level>}),
 * capped at {@link #MAX_RECTS} a body. Thick patches facing up, back or out raise a few small tufts.
 *
 * <p>Plugged into {@link BodyBaker#mould}: the bake lifts each rect 0.15 px off its face on the full mesh only, and
 * the mid and far tiers take its colour into their averages. Fungal growths, flesh, eyes and metal take none.
 */
public final class BloomMould {
    private BloomMould() {}

    public static final int MAX_SIDE = 16, MAX_RECTS = 100, MAX_TUFTS = 8, LEVELS = 6;
    /**
     * Mould style (mockups 2026-12-19, Jams found the first pass rough): A = 4 px speckle (the first pass), B = 8 px
     * patches with a sparse fringe, following body regions, C = whole-face coats by region. Mockup switch.
     */
    static final String STYLE = System.getProperty("relicforge.mouldStyle", "B");
    static final int CELL = STYLE.equals("A") ? 4 : 8;
    static final double NOISE = STYLE.equals("A") ? 5 : 8;
    static final int RECT_CAP = STYLE.equals("A") ? MAX_RECTS : 40;
    /** The plain head (one box): eyes and mouth come as decals from this pass. */
    public static final String PLAIN_HEAD = "inf_head_plain";
    /** The field's cut and the step between levels. */
    static final double CUT = 0.5, STEP = 0.05;
    /** Field base by stage (Turned, Rooted, Fruiting). */
    static final double[] STAGE_BASE = {-0.06, 0.10, 0.27};
    /** A growth's root raises the field this much, falling off over {@link #ROOT_REACH} px. */
    static final double ROOT_BOOST = 0.4, ROOT_REACH = 8;
    /** Materials that never take mould (besides fungal ones, which end in a biome name). */
    static final Set<String> BARE = Set.of("bone", "teeth", "gum", "muscle", "pustule", "membrane", "dark",
            "inf_eye_cloud", "inf_metal", "inf_white");

    /** Turns the pass on in the bake. Idempotent. */
    public static void install() {
        BodyBaker.mould = BloomMould::coat;
    }

    /** The coat for a Bloomed body; {@link BodyBaker.Coat#NONE} for anything else. Pure. */
    public static BodyBaker.Coat coat(BodyAssembly.Assembled body, BodyGenome g) {
        if (!BloomBodies.bloomed(g)) return BodyBaker.Coat.NONE;
        BloomKind kind = BloomKind.of(g.seed());
        return coat(body, g.seed(), kind, PLAIN_HEAD.equals(g.head()));
    }

    static boolean fungal(String mat) {
        for (String b : BloomKind.BIOMES) if (mat.endsWith("_" + b)) return true;
        return false;
    }

    static boolean bare(String mat) {
        return fungal(mat) || BARE.contains(mat);
    }

    record Solid(double[] rot, double[] o, double stretch, double[] lo, double[] hi) {
        /** body point -> this cube's frame (y back out of the stretch) */
        boolean holds(double x, double y, double z) {
            double dx = x - o[0], dy = y - o[1], dz = z - o[2];
            double qx = rot[0] * dx + rot[3] * dy + rot[6] * dz;
            double qy = (rot[1] * dx + rot[4] * dy + rot[7] * dz) / stretch;
            double qz = rot[2] * dx + rot[5] * dy + rot[8] * dz;
            double e = 1e-3;
            return qx > lo[0] - e && qx < hi[0] + e && qy > lo[1] - e && qy < hi[1] + e && qz > lo[2] - e && qz < hi[2] + e;
        }
    }

    record Cell(int bone, int cube, int face, int cols, int rows, float w, float h, int[] level) {}

    public static BodyBaker.Coat coat(BodyAssembly.Assembled body, long seed, BloomKind kind) {
        return coat(body, seed, kind, false);
    }

    public static BodyBaker.Coat coat(BodyAssembly.Assembled body, long seed, BloomKind kind, boolean plainHead) {
        BloomStrain strain = kind.strain();
        boolean blind = strain == BloomStrain.BLIND;
        List<BodyAssembly.Placed> bones = body.bones();
        BodyPose.Frames fr = BodyPose.fk(body, null);
        int s32 = (int) Seeds.mix(seed & 0xFFFFFFFFFFFFL);
        List<Solid> solids = new ArrayList<>();
        List<int[]> owner = new ArrayList<>();
        List<double[]> roots = new ArrayList<>();
        for (int b = 0; b < bones.size(); b++) {
            BodyAssembly.Placed p = bones.get(b);
            Mat4 m = fr.world()[b];
            double[] rot = m.rotation(), o = m.origin();
            double[] best = null;
            double bestD = Double.MAX_VALUE;
            for (int c = 0; c < p.cubes().size(); c++) {
                BodyPart.Cube cube = p.cubes().get(c);
                solids.add(new Solid(rot, o, p.stretch(), cube.from(), cube.to()));
                owner.add(new int[]{b, c});
                if (fungal(cube.mat())) {
                    double[] ctr = world(m, p.stretch(), (cube.from()[0] + cube.to()[0]) / 2, (cube.from()[1] + cube.to()[1]) / 2,
                            (cube.from()[2] + cube.to()[2]) / 2);
                    double d = dist(ctr, o);
                    if (d < bestD) {
                        bestD = d;
                        best = ctr;
                    }
                }
            }
            if (best != null && p.kind() == BodyAssembly.Kind.GROWTH) roots.add(best);
        }
        int stage = Math.max(1, Math.min(3, kind.stage()));
        double[][] cs = new double[4][3];
        List<Cell> cells = new ArrayList<>();
        for (int k = 0; k < solids.size(); k++) {
            int b = owner.get(k)[0], c = owner.get(k)[1];
            BodyAssembly.Placed p = bones.get(b);
            BodyPart.Cube cube = p.cubes().get(c);
            if (cube.tex() != null) continue;
            Mat4 m = fr.world()[b];
            for (int f = 0; f < 6; f++) {
                String mat = cube.faces() != null ? cube.faces().getOrDefault(FaceUv.FACES[f], cube.mat()) : cube.mat();
                if (bare(mat)) continue;
                float[] size = FaceUv.size(cube, f, p.stretch());
                float w = size[0], h = size[1];
                if (w < 2 || h < 2) continue;
                corners(cube, f, cs);
                double[] n = turn(m, NORMALS[f]);
                boolean faceFront = (p.kind() == BodyAssembly.Kind.HEAD || p.kind() == BodyAssembly.Kind.JAW) && n[2] < -0.5;
                if (plainHead && faceFront && !blind) continue;   // the face decals' own face (no z-fight, keeps the read)
                if (n[1] < -0.6) continue;   // undersides: soles, chins, hems (unseen, and a sole carries the foot point)
                int cols = (int) Math.ceil(w / CELL - 1e-6), rows = (int) Math.ceil(h / CELL - 1e-6);
                int[] lv = new int[cols * rows];
                java.util.Arrays.fill(lv, -1);
                for (int j = 0; j < rows; j++) {
                    for (int i = 0; i < cols; i++) {
                        double a0 = i * CELL, a1 = Math.min(w, (i + 1) * CELL), b0 = j * CELL, b1 = Math.min(h, (j + 1) * CELL);
                        if (a1 - a0 < 2 || b1 - b0 < 2) continue;
                        double s = (a0 + a1) / 2 / w, t = (b0 + b1) / 2 / h;
                        double[] q = at(cs, s, t);
                        double[] pw = world(m, p.stretch(), q[0], q[1], q[2]);
                        if (covered(solids, k, pw[0] + n[0] * 0.3, pw[1] + n[1] * 0.3, pw[2] + n[2] * 0.3)) continue;
                        if (STYLE.equals("C")) {   // one reading per face, at its centre
                            q = at(cs, 0.5, 0.5);
                            pw = world(m, p.stretch(), q[0], q[1], q[2]);
                        }
                        double v = noise(pw[0] / NOISE, pw[1] / NOISE, pw[2] / NOISE, s32) * 0.55
                                + unit(Seeds.mix(s32 ^ ((long) b << 40) ^ ((long) c << 28) ^ ((long) f << 24) ^ (i << 12) ^ j)) * 0.15
                                * (STYLE.equals("C") ? 0 : 1) + (STYLE.equals("C") ? 0.075 : 0) + STAGE_BASE[stage - 1] + region(p, n) + signature(strain, p, n);
                        double near = Double.MAX_VALUE;
                        for (double[] r : roots) near = Math.min(near, dist(pw, r));
                        // The face keeps its read (the Dweller's feelers root at the mouth): no root boost there.
                        boolean face = (p.kind() == BodyAssembly.Kind.HEAD || p.kind() == BodyAssembly.Kind.JAW) && n[2] < -0.5;
                        if (near < ROOT_REACH && !face) v += ROOT_BOOST * (1 - near / ROOT_REACH);
                        if (v >= CUT) lv[j * cols + i] = Math.min(LEVELS - 1, (int) ((v - CUT) / STEP));
                        else if (STYLE.equals("B") && v >= CUT - 0.08) lv[j * cols + i] = 0;   // the patch's sparse fringe
                    }
                }
                cells.add(new Cell(b, c, f, cols, rows, w, h, lv));
            }
        }
        // Greedy rects per face.
        record Patch(int bone, int cube, int face, float a0, float b0, float a1, float b1, float w, float h, int level) {
            float area() { return (a1 - a0) * (b1 - b0); }
        }
        List<Patch> patches = new ArrayList<>();
        int maxRun = MAX_SIDE / CELL;
        for (Cell cl : cells) {
            boolean[] used = new boolean[cl.level.length];
            for (int j = 0; j < cl.rows; j++) {
                for (int i = 0; i < cl.cols; i++) {
                    int L = cl.level[j * cl.cols + i];
                    if (L < 0 || used[j * cl.cols + i]) continue;
                    int w = 1;
                    while (i + w < cl.cols && w < maxRun && cl.level[j * cl.cols + i + w] == L && !used[j * cl.cols + i + w]) w++;
                    int h = 1;
                    grow:
                    while (j + h < cl.rows && h < maxRun) {
                        for (int x = 0; x < w; x++) {
                            int ix = (j + h) * cl.cols + i + x;
                            if (cl.level[ix] != L || used[ix]) break grow;
                        }
                        h++;
                    }
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) used[(j + y) * cl.cols + i + x] = true;
                    patches.add(new Patch(cl.bone, cl.cube, cl.face, i * CELL, j * CELL, Math.min(cl.w, (i + w) * CELL),
                            Math.min(cl.h, (j + h) * CELL), cl.w, cl.h, L));
                }
            }
        }
        if (patches.size() > RECT_CAP) {
            patches.sort(Comparator.comparingInt(Patch::level).thenComparingDouble(Patch::area).reversed());
            patches = new ArrayList<>(patches.subList(0, RECT_CAP));
        }
        String biome = kind.biomeId();
        List<BodyBaker.Rect> rects = new ArrayList<>(patches.size());
        float inv = 1f / FacsimileAtlas.SIZE;
        for (Patch pt : patches) {
            FacsimileAtlas.Region reg = FacsimileAtlas.get("inf_film_" + biome + "_" + pt.level);
            if (reg == null) continue;
            int pw = Math.max(1, Math.min(reg.w(), Math.round(pt.a1 - pt.a0))), ph = Math.max(1, Math.min(reg.h(), Math.round(pt.b1 - pt.b0)));
            long hv = Seeds.mix(s32 ^ ((long) pt.bone << 32) ^ ((long) pt.cube << 20) ^ ((long) pt.face << 16) ^ ((long) pt.a0 * 31 + (long) pt.b0));
            int ox = (int) Math.floorMod(hv, (long) (reg.w() - pw + 1)), oy = (int) Math.floorMod(hv >>> 20, (long) (reg.h() - ph + 1));
            rects.add(new BodyBaker.Rect(pt.bone, pt.cube, pt.face, pt.a0 / pt.w, pt.b0 / pt.h, pt.a1 / pt.w, pt.b1 / pt.h,
                    (reg.x() + ox) * inv, (reg.y() + oy) * inv, (reg.x() + ox + pw) * inv, (reg.y() + oy + ph) * inv));
        }
        // Tufts: on the thickest patches that face up, back or out (never down or forward).
        List<BodyBaker.Tuft> tufts = new ArrayList<>();
        List<Patch> thick = new ArrayList<>(patches);
        thick.sort(Comparator.comparingInt(Patch::level).reversed());
        String tuftMat = "inf_mould_" + biome;
        for (Patch pt : thick) {
            if (tufts.size() >= MAX_TUFTS || pt.level < 3) break;
            BodyAssembly.Placed p = bones.get(pt.bone);
            // Not on legs or forearms: a tuft there would widen the limb's box (feet, grips and IK read those).
            if (p.kind() == BodyAssembly.Kind.LEG || (p.kind() == BodyAssembly.Kind.ARM && !"upper".equals(p.role()))) continue;
            if (!STYLE.equals("A") && !(p.kind() == BodyAssembly.Kind.HEAD || p.kind() == BodyAssembly.Kind.TORSO
                    || (p.kind() == BodyAssembly.Kind.ARM && "upper".equals(p.role())))) continue;
            double[] n = turn(fr.world()[pt.bone], NORMALS[pt.face]);
            if (n[1] < -0.5 || n[2] < -0.5) continue;
            BodyPart.Cube cube = p.cubes().get(pt.cube);
            long hv = Seeds.mix(s32 * 31L + pt.bone * 977L + pt.cube * 131L + pt.face);
            int size = 1 + (int) Math.floorMod(hv >>> 16, 2L);
            float spanA = pt.a1 - pt.a0 - size, spanB = pt.b1 - pt.b0 - size;
            if (spanA < 0 || spanB < 0) continue;
            float a = pt.a0 + (float) Math.floorMod(hv, (long) Math.max(1, (int) spanA + 1));
            float bb = pt.b0 + (float) Math.floorMod(hv >>> 8, (long) Math.max(1, (int) spanB + 1));
            corners(cube, pt.face, cs);
            double[] q0 = at(cs, a / pt.w, bb / pt.h), q1 = at(cs, (a + size) / pt.w, (bb + size) / pt.h);
            double st = p.stretch();
            double[] out = NORMALS[pt.face];
            double[] from = new double[3], to = new double[3];
            for (int x = 0; x < 3; x++) {
                double lo = Math.min(q0[x], q1[x]), hi = Math.max(q0[x], q1[x]);
                double reach = x == 1 ? size / st : size;
                if (out[x] > 0) { lo = q0[x]; hi = q0[x] + reach; }
                else if (out[x] < 0) { hi = q0[x]; lo = q0[x] - reach; }
                from[x] = lo;
                to[x] = hi;
            }
            tufts.add(new BodyBaker.Tuft(pt.bone, new BodyPart.Cube(from, to, tuftMat, java.util.Map.of())));
        }
        // Largest first (texel area = UV span x atlas size): the mid mesh's reduced coat is a prefix.
        rects.sort(Comparator.comparingDouble((BodyBaker.Rect r) -> (r.u1() - r.u0()) * (r.v1() - r.v0())).reversed());
        List<BodyBaker.Rect> face = new ArrayList<>();
        if (plainHead) decals(bones, stage, blind, face);
        return new BodyBaker.Coat(List.copyOf(rects), List.copyOf(tufts), List.copyOf(face));
    }

    /**
     * The plain head's face (FaceUv: s from the top-left as seen from outside, t down): eyes (dark, clouded from
     * Rooted, none on a Blind: its eyes are under the mould) and a slack mouth, drawn like the old voxel head's.
     */
    static void decals(List<BodyAssembly.Placed> bones, int stage, boolean blind, List<BodyBaker.Rect> rects) {
        for (int b = 0; b < bones.size(); b++) {
            BodyAssembly.Placed p = bones.get(b);
            if (p.kind() != BodyAssembly.Kind.HEAD || p.cubes().isEmpty()) continue;
            FacsimileAtlas.Region dark = FacsimileAtlas.get("dark"), eye = FacsimileAtlas.get(stage > 1 ? "inf_eye_cloud" : "dark");
            if (dark == null || eye == null) return;
            float inv = 1f / FacsimileAtlas.SIZE;
            if (!blind) {
                for (float s0 : new float[]{1 / 8f, 5 / 8f})
                    rects.add(new BodyBaker.Rect(b, 0, 0, s0, 3 / 8f, s0 + 2 / 8f, 4 / 8f,
                            (eye.x() + 1) * inv, (eye.y() + 1) * inv, (eye.x() + 3) * inv, (eye.y() + 2) * inv));
            }
            rects.add(new BodyBaker.Rect(b, 0, 0, 2 / 8f, 6 / 8f, 6 / 8f, 7 / 8f,
                    (dark.x() + 1) * inv, (dark.y() + 1) * inv, (dark.x() + 5) * inv, (dark.y() + 2) * inv));
            return;
        }
    }

    /**
     * Each strain's mould signature, so plain bodies still read apart (with clothes, build and posture): Dweller round
     * the mouth and scalp, Ward chest and gut, Stack down the spine, Bulwark shoulders and upper arms, Quillgunner one
     * forearm, Blind the whole head, eyes included.
     */
    static double signature(BloomStrain strain, BodyAssembly.Placed p, double[] n) {
        boolean up = n[1] > 0.6, back = n[2] > 0.5, front = n[2] < -0.5;
        BodyAssembly.Kind k = p.kind();
        boolean head = k == BodyAssembly.Kind.HEAD || k == BodyAssembly.Kind.JAW, torso = k == BodyAssembly.Kind.TORSO;
        boolean upperArm = k == BodyAssembly.Kind.ARM && "upper".equals(p.role()), foreArm = k == BodyAssembly.Kind.ARM && !"upper".equals(p.role());
        return switch (strain) {
            case DWELLER -> head ? (up ? 0.12 : 0.08) : 0;
            case WARD -> torso ? (front ? 0.3 : 0.1) : 0;
            case STACK -> torso && back ? 0.35 : head && back ? 0.15 : 0;
            case BULWARK -> (torso && up) || upperArm ? 0.25 : 0;
            case QUILLGUNNER -> foreArm && p.side() > 0 ? 0.45 : 0;
            case BLIND -> head ? (front ? 0.75 : 0.3) : 0;
        };
    }

    static double region(BodyAssembly.Placed p, double[] n) {
        boolean up = n[1] > 0.6, back = n[2] > 0.5, front = n[2] < -0.5;
        return switch (p.kind()) {
            case HEAD, JAW -> up ? 0.18 : front ? -0.35 : 0;
            case TORSO, NECK -> (up ? 0.15 : 0) + (back ? 0.12 : 0) - (front ? 0.05 : 0);
            case ARM -> "upper".equals(p.role()) ? 0.05 : -0.15;
            case LEG -> "upper".equals(p.role()) ? -0.08 : -0.2;
            default -> 0;
        };
    }

    static boolean covered(List<Solid> solids, int self, double x, double y, double z) {
        for (int k = 0; k < solids.size(); k++) if (k != self && solids.get(k).holds(x, y, z)) return true;
        return false;
    }

    static final double[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    /** A face's corners TL, TR, BR, BL in the cube's frame (as BodyBaker.corners: s runs TL->TR, t runs TL->BL). */
    static void corners(BodyPart.Cube c, int f, double[][] out) {
        double x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        double[][] q = switch (f) {
            case 0 -> new double[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
            case 1 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
            case 2 -> new double[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
            case 3 -> new double[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case 4 -> new double[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};
        };
        for (int k = 0; k < 4; k++) System.arraycopy(q[k], 0, out[k], 0, 3);
    }

    static double[] at(double[][] cs, double s, double t) {
        double[] r = new double[3];
        for (int a = 0; a < 3; a++) r[a] = cs[0][a] + s * (cs[1][a] - cs[0][a]) + t * (cs[3][a] - cs[0][a]);
        return r;
    }

    static double[] world(Mat4 m, double stretch, double x, double y, double z) {
        return m.apply(x, y * stretch, z);
    }

    static double[] turn(Mat4 m, double[] v) {
        double[] r = m.rotation();
        return new double[]{r[0] * v[0] + r[1] * v[1] + r[2] * v[2], r[3] * v[0] + r[4] * v[1] + r[5] * v[2],
                r[6] * v[0] + r[7] * v[1] + r[8] * v[2]};
    }

    static double dist(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise, 0..1. */
    static double noise(double x, double y, double z, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
        double acc = 0;
        for (int dx = 0; dx < 2; dx++)
            for (int dy = 0; dy < 2; dy++)
                for (int dz = 0; dz < 2; dz++) {
                    double w = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
                    long h = Seeds.mix(((long) (ix + dx) * 73856093L) ^ ((long) (iy + dy) * 19349663L) ^ ((long) (iz + dz) * 83492791L) ^ ((long) seed << 21));
                    acc += w * unit(h);
                }
        return acc;
    }

    static double smooth(double f) {
        return f * f * (3 - 2 * f);
    }
}
