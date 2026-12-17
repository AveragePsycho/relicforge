package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipLibrary;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.FaceUv;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomDress;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework W1: baked bodies draw exactly what FacsimileModel's body pass draws, less only faces that can't be
 * seen, with the same texture rectangles and colours; bones welded into few parts.
 */
class BakeMeshTest {
    /** The eight reference kinds: dweller 1-3, ward 2, stack 3, bulwark 3, quillgunner 2, blind 3 ashen. */
    static final BloomKind[] KINDS = {
            new BloomKind(BloomStrain.DWELLER, 1, 0), new BloomKind(BloomStrain.DWELLER, 2, 0), new BloomKind(BloomStrain.DWELLER, 3, 0),
            new BloomKind(BloomStrain.WARD, 2, 0), new BloomKind(BloomStrain.STACK, 3, 0), new BloomKind(BloomStrain.BULWARK, 3, 0),
            new BloomKind(BloomStrain.QUILLGUNNER, 2, 0), new BloomKind(BloomStrain.BLIND, 3, 1)};

    private static BodyPool pool;

    static synchronized BodyPool pool() throws IOException {
        if (pool == null) pool = FacsimileTest.pool();
        return pool;
    }

    /** A reference body: its genome, assembly, skin and full bake. */
    record Ref(BloomKind kind, BodyGenome g, BodyAssembly.Assembled body, String skin, BakedBody baked) {}

    static Ref ref(BloomKind k, long r) throws IOException {
        long seed = k.stamp(r);
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool(), g);
        String skin = pool().get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        return new Ref(k, g, a, skin, BodyBaker.bake(a, g, skin, true));
    }

    static List<Ref> refs() throws IOException {
        List<Ref> out = new ArrayList<>();
        for (BloomKind k : KINDS) out.add(ref(k, 7));
        return out;
    }

    /** Every bone's frame in the still pose (the pose welded bones are fixed in). */
    static Mat4[] still(BodyAssembly.Assembled a) {
        return BodyPose.fk(a, BodyAnimator.pose(a, ClipLibrary.baseInput())).world();
    }

    /** A face's grid cell by its first corner (1 px), and the cells a nearby corner could round into. */
    private static String cell(double[][] c) {
        return Math.floor(c[0][0]) + "," + Math.floor(c[0][1]) + "," + Math.floor(c[0][2]);
    }

    private static List<String> cells(double[][] c) {
        List<String> out = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++)
                    out.add(Math.floor(c[0][0] + dx * 0.01) + "," + Math.floor(c[0][1] + dy * 0.01) + "," + Math.floor(c[0][2] + dz * 0.01));
        return out;
    }

    private static boolean close(double[][] a, double[][] b) {
        for (int k = 0; k < 4; k++) for (int x = 0; x < 3; x++) if (Math.abs(a[k][x] - b[k][x]) > 1e-3) return false;
        return true;
    }

    private static final int[] EMIT = {0, 3, 2, 1};

    @Test
    void fullMeshIsEveryDrawnFaceLessHiddenOnes() throws IOException {
        for (Ref r : refs()) {
            Mat4[] w = still(r.body());
            // The reference: every face FacsimileModel draws in the body pass, in body space, corners as it emits them.
            List<double[][]> want = new ArrayList<>();
            List<int[]> source = new ArrayList<>();
            List<BodyAssembly.Placed> bones = r.body().bones();
            for (int i = 0; i < bones.size(); i++) {
                BodyAssembly.Placed b = bones.get(i);
                Mat4 m = w[i].scale(1, b.stretch(), 1);
                for (int c = 0; c < b.cubes().size(); c++) {
                    BodyPart.Cube cube = b.cubes().get(c);
                    if (FacsimileAtlas.special(cube.mat())) continue;
                    for (int f = 0; f < 6; f++) {
                        if (cube.texOf(FaceUv.FACES[f]) != null) continue;
                        want.add(faceCorners(cube, f, m));
                        source.add(new int[]{i, c, f});
                    }
                }
            }
            // The baked quads, posed still, each matched to one reference face (corners within 1e-3 px, in order).
            float[] out = new float[r.baked().parts * 12];
            stillPose(r, out);
            List<double[][]> got = new ArrayList<>();
            for (int p = 0; p < r.baked().parts; p++) {
                BakedMesh mesh = r.baked().full[p];
                for (int q = 0; q < mesh.quads; q++) got.add(quadCorners(mesh, q, out, p));
            }
            Map<String, List<Integer>> index = new HashMap<>();
            for (int i = 0; i < want.size(); i++) index.computeIfAbsent(cell(want.get(i)), k -> new ArrayList<>()).add(i);
            boolean[] matched = new boolean[want.size()];
            for (double[][] g : got) {
                int hit = -1;
                for (String k : cells(g)) {
                    for (int i : index.getOrDefault(k, List.of())) {
                        if (!matched[i] && close(want.get(i), g)) {
                            hit = i;
                            break;
                        }
                    }
                    if (hit >= 0) break;
                }
                assertTrue(hit >= 0, r.kind().key() + ": a baked face FacsimileModel never draws");
                matched[hit] = true;
            }
            int removed = 0;
            for (int i = 0; i < want.size(); i++) {
                if (matched[i]) continue;
                removed++;
                int[] s = source.get(i);
                assertTrue(provenHidden(r, w, s[0], s[1], s[2]), r.kind().key() + ": face " + FaceUv.FACES[s[2]] + " of cube "
                        + s[1] + " on bone " + s[0] + " was dropped but can be seen");
            }
            int total = want.size();
            System.out.printf("%-18s faces %5d, hidden removed %5d (%.0f%%), verts full %6d mid %5d far %4d (FacsimileModel %6d)%n",
                    r.kind().key(), total, removed, 100.0 * removed / total, r.baked().vertsFull, r.baked().vertsMid, r.baked().vertsFar, total * 4);
            assertTrue(r.baked().vertsMid < r.baked().vertsFull);
        }
    }

    /** Pose every part still: the parts' own bones in the still pose (what Pose gives for clip offsets = still). */
    static void stillPose(Ref r, float[] out) {
        Mat4[] w = still(r.body());
        for (int p = 0; p < r.baked().parts; p++) {
            Mat4 m = w[r.baked().bone[p]];
            for (int row = 0; row < 3; row++) for (int c = 0; c < 4; c++) out[p * 12 + row * 4 + c] = (float) m.get(row, c);
        }
    }

    static double[][] quadCorners(BakedMesh mesh, int q, float[] world, int part) {
        double[][] c = new double[4][3];
        int o = part * 12;
        for (int k = 0; k < 4; k++) {
            int at = q * BakedMesh.STRIDE + 3 + k * 5;
            double x = mesh.q[at], y = mesh.q[at + 1], z = mesh.q[at + 2];
            for (int a = 0; a < 3; a++) c[k][a] = world[o + a * 4] * x + world[o + a * 4 + 1] * y + world[o + a * 4 + 2] * z + world[o + a * 4 + 3];
        }
        return c;
    }

    /** Corners of a face as FacsimileModel emits them (top-left, bottom-left, bottom-right, top-right), through m. */
    static double[][] faceCorners(BodyPart.Cube c, int f, Mat4 m) {
        double x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        double[][] q = switch (f) {
            case 0 -> new double[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
            case 1 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
            case 2 -> new double[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
            case 3 -> new double[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case 4 -> new double[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};
        };
        double[][] out = new double[4][];
        for (int k = 0; k < 4; k++) out[k] = m.apply(q[EMIT[k]][0], q[EMIT[k]][1], q[EMIT[k]][2]);
        return out;
    }

    /**
     * A dropped face: its 9 sample points (corners, edge middles, centre), pushed 0.01 px out, all lie inside one other
     * cube of its part (so no sample of it can be seen).
     */
    static boolean provenHidden(Ref r, Mat4[] w, int bone, int cube, int f) {
        BodyAssembly.Placed b = r.body().bones().get(bone);
        BodyPart.Cube c = b.cubes().get(cube);
        Mat4 m = w[bone].scale(1, b.stretch(), 1);
        double[] lo = c.from(), hi = c.to();
        int axis = f < 2 ? 2 : f < 4 ? 0 : 1;
        boolean top = f == 1 || f == 3 || f == 4;
        double[] n = new double[3];
        n[axis] = top ? 1 : -1;
        int ua = axis == 0 ? 1 : 0, va = axis == 2 ? 1 : 2;
        double[] o0 = m.apply(0, 0, 0), o1 = m.apply(n[0], n[1] / Math.max(1e-9, b.stretch()), n[2]);
        double[] dir = {o1[0] - o0[0], o1[1] - o0[1], o1[2] - o0[2]};
        double len = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        int part = r.baked().partOf[bone];
        List<BodyAssembly.Placed> bones = r.body().bones();
        for (int j = 0; j < bones.size(); j++) {
            if (r.baked().partOf[j] != part) continue;
            BodyAssembly.Placed ob = bones.get(j);
            Mat4 om = w[j].scale(1, ob.stretch(), 1);
            for (int oc = 0; oc < ob.cubes().size(); oc++) {
                if (j == bone && oc == cube) continue;
                BodyPart.Cube other = ob.cubes().get(oc);
                if (FacsimileAtlas.special(other.mat()) || other.textured()) continue;
                boolean all = true;
                for (int su = 0; su < 3 && all; su++) {
                    for (int sv = 0; sv < 3 && all; sv++) {
                        double[] p = new double[3];
                        p[axis] = top ? hi[axis] : lo[axis];
                        p[ua] = lo[ua] + (hi[ua] - lo[ua]) * su / 2.0;
                        p[va] = lo[va] + (hi[va] - lo[va]) * sv / 2.0;
                        double[] wp = m.apply(p[0], p[1], p[2]);
                        for (int a = 0; a < 3; a++) wp[a] += dir[a] / len * 0.01;
                        all = inside(om, other, wp);
                    }
                }
                if (all) return true;
            }
        }
        return false;
    }

    /** Whether world point p is in cube c drawn through m (solved by Gauss elimination: m is affine). */
    private static boolean inside(Mat4 m, BodyPart.Cube c, double[] p) {
        double[][] a = new double[3][4];
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) a[row][col] = m.get(row, col);
            a[row][3] = p[row] - m.get(row, 3);
        }
        for (int i = 0; i < 3; i++) {
            int piv = i;
            for (int k = i + 1; k < 3; k++) if (Math.abs(a[k][i]) > Math.abs(a[piv][i])) piv = k;
            double[] t = a[i];
            a[i] = a[piv];
            a[piv] = t;
            if (Math.abs(a[i][i]) < 1e-12) return false;
            for (int k = 0; k < 3; k++) {
                if (k == i) continue;
                double f = a[k][i] / a[i][i];
                for (int col = i; col < 4; col++) a[k][col] -= f * a[i][col];
            }
        }
        for (int i = 0; i < 3; i++) {
            double v = a[i][3] / a[i][i];
            double lo = Math.min(c.from()[i], c.to()[i]), hi = Math.max(c.from()[i], c.to()[i]);
            if (v < lo - 1e-4 || v > hi + 1e-4) return false;
        }
        return true;
    }

    @Test
    void texturesAndColoursMatchFacsimileModel() throws IOException {
        for (Ref r : refs()) {
            int[] dyes = BloomDress.of(r.g().seed()).dyes();
            for (BakedMesh[] level : new BakedMesh[][]{r.baked().full, r.baked().mid}) {
                for (BakedMesh mesh : level) {
                    for (int q = 0; q < mesh.quads; q++) {
                        int s = mesh.src[q];
                        int bone = s >>> 16, ci = (s >>> 3) & 0x1FFF, f = s & 7;
                        if (ci == BodyBaker.HULL) continue;   // a mid hull (checked below)
                        BodyAssembly.Placed b = r.body().bones().get(bone);
                        BodyPart.Cube c = b.cubes().get(ci);
                        String mat = c.faces().getOrDefault(FaceUv.FACES[f], c.mat());
                        boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
                        float[] sz = FaceUv.size(c, f, b.stretch());
                        float[] uv = FaceUv.rect(FaceUv.region(r.skin(), mat), f, sz[0], sz[1], r.g().seed() + bone * 977L + ci * 131L);
                        int o = q * BakedMesh.STRIDE;
                        assertEquals(uv[0], mesh.q[o + 3 + 3]);
                        assertEquals(uv[1], mesh.q[o + 3 + 4]);
                        assertEquals(uv[0], mesh.q[o + 8 + 3]);
                        assertEquals(uv[3], mesh.q[o + 8 + 4]);
                        assertEquals(uv[2], mesh.q[o + 13 + 3]);
                        assertEquals(uv[3], mesh.q[o + 13 + 4]);
                        assertEquals(uv[2], mesh.q[o + 18 + 3]);
                        assertEquals(uv[1], mesh.q[o + 18 + 4]);
                        int rgb = skin ? r.g().tint() & 0xFFFFFF : BloomDress.slot(mat) >= 0 ? dyes[BloomDress.slot(mat)] & 0xFFFFFF : 0xFFFFFF;
                        assertEquals(rgb, mesh.rgb(q), r.kind().key() + " colour of " + mat);
                        assertEquals(f, mesh.face(q));
                        assertEquals(c.mat().equals("glow"), mesh.glow(q));
                    }
                }
            }
        }
    }

    @Test
    void bonesWeldIntoFewParts() throws IOException {
        for (Ref r : refs()) {
            int bones = r.body().bones().size(), parts = r.baked().parts;
            System.out.printf("%-18s bones %2d -> parts %2d%n", r.kind().key(), bones, parts);
            assertTrue(parts <= BodyBaker.MAX_PARTS);
            assertTrue(parts < bones);
            assertTrue(r.baked().headPart >= 0);
            for (byte role : new byte[]{BakedBody.TORSO, BakedBody.HEAD, BakedBody.ARM_UPPER_L, BakedBody.ARM_UPPER_R,
                    BakedBody.LEG_UPPER_L, BakedBody.LEG_UPPER_R})
                assertTrue(r.baked().part(role) >= 0, r.kind().key() + " role " + role);
            for (int p = 0; p < parts; p++) assertTrue(r.baked().parent[p] < p, "parents before children");
            // The far mesh only on trunk, head, upper arms and upper legs.
            for (int p = 0; p < parts; p++) {
                byte role = r.baked().role[p];
                boolean host = role == BakedBody.TORSO || role == BakedBody.HEAD || role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R
                        || role == BakedBody.LEG_UPPER_L || role == BakedBody.LEG_UPPER_R;
                if (!host) assertEquals(0, r.baked().far[p].quads);
            }
        }
    }

    @Test
    void midHullsCoverTheBody() throws IOException {
        for (Ref r : refs()) {
            int hulls = 0;
            for (int p = 0; p < r.baked().parts; p++) {
                BakedMesh m = r.baked().mid[p];
                for (int q = 0; q < m.quads; q++) if (((m.src[q] >>> 3) & 0x1FFF) == BodyBaker.HULL) hulls++;
            }
            assertTrue(hulls >= 6 * 8, r.kind().key() + ": hull faces for trunk, head and limbs, " + hulls);
        }
    }

    @Test
    void midKeepsTheLargestCubesAndEveryPart() throws IOException {
        for (Ref r : refs()) {
            int cubes = 0;
            for (int p = 0; p < r.baked().parts; p++) {
                java.util.Set<Integer> seen = new java.util.HashSet<>();
                for (int q = 0; q < r.baked().mid[p].quads; q++) seen.add(r.baked().mid[p].src[q] >>> 3);
                cubes += seen.size();
                if (r.baked().full[p].quads > 0) assertTrue(r.baked().mid[p].quads > 0, "every drawn part keeps a cube");
            }
            assertTrue(cubes <= BodyBaker.MID_BOXES, r.kind().key() + " mid cubes " + cubes);
        }
    }

    @Test
    void farTexelIsWhite() throws IOException {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(
                java.nio.file.Path.of("src/main/resources/assets/relicforge/textures/entity/facsimile.png").toFile());
        assertEquals(FacsimileAtlas.SIZE, img.getWidth());
        assertEquals(0xFFFFFFFF, img.getRGB(BodyBaker.WHITE_X, BodyBaker.WHITE_Y), "the far mesh's white texel");
    }

    @Test
    void standInIsCheapAndShaped() {
        long seed = KINDS[4].stamp(99);
        BakedBody s = BakedBody.farOnly(seed);
        assertTrue(s.standIn);
        assertEquals(6, s.parts);
        assertTrue(s.vertsFar > 0);
        for (int i = 0; i < 2000; i++) BakedBody.farOnly(KINDS[i % KINDS.length].stamp(i));
        int n = 5000;
        long t = System.nanoTime();
        for (int i = 0; i < n; i++) BakedBody.farOnly(KINDS[i % KINDS.length].stamp(i * 31L));
        double us = (System.nanoTime() - t) / 1000.0 / n;
        System.out.printf("farOnly stand-in: %.1f us (target 20)%n", us);
        assertTrue(us < 60, "stand-in " + us + " us");
    }
}
