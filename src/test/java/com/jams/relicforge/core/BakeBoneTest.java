package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.BonedBody;
import com.jams.relicforge.core.bake.BonedEmitter;
import com.jams.relicforge.core.bake.ClipLibrary;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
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
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework W7: a Facsimile's per-bone bake (BodyBaker.bakeBones), posed on the live bone frames, draws exactly the
 * quads FacsimileModel's per-cube body pass draws (same corners, texture rectangles, colours, lighting), less only
 * faces hidden inside another cube of the same bone; carving, borrowed heads, thralls and fixtures come out as before.
 */
class BakeBoneTest {
    /** The 8 Bloomed reference kinds and the non-Bloomed bodies the spec names. */
    static Map<String, BodyGenome> bodies(BodyPool pool) {
        Map<String, BodyGenome> out = new LinkedHashMap<>();
        for (BloomKind k : BakeMeshTest.KINDS) out.put(k.key(), BloomBodies.genome(k.stamp(7)));
        out.put("mimic (generated)", BodyGenerator.generate(pool, 11));
        out.put("sea", BodyGenerator.sea(pool, 5, 3));
        out.put("puppet", BossBodies.puppet(pool, 3));
        out.put("leviathan small", LeviathanBody.small(pool, 2));
        BodyGenome legs = null, fixtures = null, head = null;
        int best = 0;
        for (long s = 1; s < 3000 && (fixtures == null || head == null || best < 9); s++) {
            BodyGenome g = BodyGenerator.generate(pool, s);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            int n = 0;
            boolean tex = false, ph = false;
            for (BodyAssembly.Placed p : a.bones()) {
                if ((p.kind() == BodyAssembly.Kind.LEG || p.kind() == BodyAssembly.Kind.ARM) && p.chain() == 0) n++;
                for (BodyPart.Cube c : p.cubes()) {
                    tex |= c.textured();
                    ph |= c.mat().equals("player_head");
                }
            }
            if (n > best) {
                best = n;
                legs = g;
            }
            if (tex && fixtures == null) fixtures = g;
            if (ph && head == null) head = g;
        }
        out.put("limbs " + best, legs);
        if (fixtures == null) fixtures = BodyGenerator.generate(pool, 21).withHead("lamp_face");
        if (head == null) head = BodyGenerator.generate(pool, 23).withHead("borrowed");
        out.put("fixtures", fixtures);
        out.put("player head", head);
        out.put("monitor head", BodyGenerator.generate(pool, 29).withHead("security_head"));
        return out;
    }

    static String skin(BodyPool pool, BodyGenome g) {
        return pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
    }

    static Mat4[] walk(BodyAssembly.Assembled a) {
        return BodyPose.fk(a, BodyAnimator.pose(a, ClipLibrary.input(a, ClipSet.WALK, 0.3f))).world();
    }

    /**
     * FacsimileModel's per-cube body pass for one body, as quads (the reference): per bone, cube, face: 4 corners in
     * emit order (body space), uv rect, colour (skin: the tint), glow. Key: bone << 16 | cube << 3 | face.
     */
    static Map<Integer, float[]> today(BodyAssembly.Assembled a, BodyGenome g, String skin, Mat4[] frames, boolean bareHeads) {
        Map<Integer, float[]> out = new LinkedHashMap<>();
        int[] dyes = BloomBodies.bloomed(g) ? BloomDress.of(g.seed()).dyes() : null;
        int tint = g.tint() & 0xFFFFFF;
        for (int i = 0; i < a.bones().size(); i++) {
            BodyAssembly.Placed p = a.bones().get(i);
            Mat4 f = frames[i];
            for (int c = 0; c < p.cubes().size(); c++) {
                BodyPart.Cube cube = p.cubes().get(c);
                boolean special = FacsimileAtlas.special(cube.mat());
                if (special && !(bareHeads && cube.mat().equals("player_head"))) continue;
                float x0 = (float) cube.from()[0], y0 = (float) cube.from()[1], z0 = (float) cube.from()[2];
                float x1 = (float) cube.to()[0], y1 = (float) cube.to()[1], z1 = (float) cube.to()[2];
                float dx = x1 - x0, dy = (float) ((y1 - y0) * p.stretch()), dz = z1 - z0;
                for (int fc = 0; fc < 6; fc++) {
                    String face = FaceUv.FACES[fc];
                    if (cube.textured() && cube.texOf(face) != null) continue;
                    String mat = cube.faces().getOrDefault(face, cube.mat());
                    boolean sk = mat.equals("skin") || !FacsimileAtlas.has(mat);
                    float w, h;
                    switch (fc) {
                        case 0, 1 -> { w = dx; h = dy; }
                        case 2, 3 -> { w = dz; h = dy; }
                        default -> { w = dx; h = dz; }
                    }
                    float[] uv = FaceUv.rect(FaceUv.region(skin, mat), fc, w, h, g.seed() + i * 977L + c * 131L);
                    int rgb = sk ? tint : 0xFFFFFF;
                    if (!sk && dyes != null && BloomDress.slot(mat) >= 0) rgb = dyes[BloomDress.slot(mat)] & 0xFFFFFF;
                    // TL, TR, BR, BL, emitted a, d, c, b (FacsimileModel.quad).
                    float[][] q = switch (fc) {
                        case 0 -> new float[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
                        case 1 -> new float[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
                        case 2 -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
                        case 3 -> new float[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
                        case 4 -> new float[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
                        default -> new float[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};
                    };
                    int[] order = {0, 3, 2, 1};
                    float[] e = new float[12 + 6];
                    for (int k = 0; k < 4; k++) {
                        float[] v = q[order[k]];
                        double[] wv = f.apply(v[0], v[1] * p.stretch(), v[2]);
                        e[k * 3] = (float) wv[0];
                        e[k * 3 + 1] = (float) wv[1];
                        e[k * 3 + 2] = (float) wv[2];
                    }
                    e[12] = uv[0];
                    e[13] = uv[1];
                    e[14] = uv[2];
                    e[15] = uv[3];
                    e[16] = rgb;
                    e[17] = cube.mat().equals("glow") ? 1 : 0;
                    out.put(i << 16 | c << 3 | fc, e);
                }
            }
        }
        return out;
    }

    /** The bake's quads posed on the same frames, keyed as {@link #today} (skin quads: the tint multiplied in). */
    static Map<Integer, float[]> baked(BonedBody b, Mat4[] frames, BakedMesh[] meshes) {
        Map<Integer, float[]> out = new LinkedHashMap<>();
        for (int i = 0; i < b.bones(); i++) {
            BakedMesh m = meshes[i];
            for (int q = 0; q < m.quads; q++) {
                // The mould coat (R6) lies over the body's own quads: not part of what FacsimileModel drew before.
                if ((m.flags[q] & BakedMesh.MOULD) != 0) continue;
                if ((m.src[q] >> 3 & 0x1FFF) >= b.source.bones().get(m.src[q] >>> 16).cubes().size()) continue;   // a tuft
                int o = q * BakedMesh.STRIDE;
                float[] e = new float[18];
                for (int k = 0; k < 4; k++) {
                    int cc = o + 3 + k * 5;
                    double[] wv = frames[i].apply(m.q[cc], m.q[cc + 1], m.q[cc + 2]);
                    e[k * 3] = (float) wv[0];
                    e[k * 3 + 1] = (float) wv[1];
                    e[k * 3 + 2] = (float) wv[2];
                }
                e[12] = m.q[o + 3 + 3];
                e[13] = m.q[o + 3 + 4];
                e[14] = m.q[o + 13 + 3];
                e[15] = m.q[o + 13 + 4];
                int rgb = m.rgb(q);
                if ((m.flags[q] & BakedMesh.SKIN) != 0) rgb = mul(rgb, b.tint);
                e[16] = rgb;
                e[17] = m.glow(q) ? 1 : 0;
                assertNull(out.put(m.src[q], e), "a quad baked twice");
            }
        }
        return out;
    }

    static int mul(int a, int b) {
        int r = Math.round(((a >> 16) & 255) * ((b >> 16) & 255) / 255f), g = Math.round(((a >> 8) & 255) * ((b >> 8) & 255) / 255f),
                bl = Math.round((a & 255) * (b & 255) / 255f);
        return r << 16 | g << 8 | bl;
    }

    /** Whether today's quad (body space) is hidden inside another solid cube of its own bone, pushed 0.01 px out. */
    static boolean hiddenInBone(BodyAssembly.Assembled a, Mat4[] frames, int key, float[] e) {
        int bone = key >> 16, cube = (key >> 3) & 0x1FFF;
        BodyAssembly.Placed p = a.bones().get(bone);
        Mat4 inv = invert(frames[bone]);
        double[][] local = new double[4][];
        for (int k = 0; k < 4; k++) local[k] = inv.apply(e[k * 3], e[k * 3 + 1], e[k * 3 + 2]);
        // outward normal in bone space (stretched): from the face's own axis
        int face = key & 7;
        double[] n = {face == 2 ? -1 : face == 3 ? 1 : 0, face == 4 ? 1 : face == 5 ? -1 : 0, face == 0 ? -1 : face == 1 ? 1 : 0};
        for (int c = 0; c < p.cubes().size(); c++) {
            if (c == cube) continue;
            BodyPart.Cube o = p.cubes().get(c);
            if (FacsimileAtlas.special(o.mat()) || o.textured()) continue;
            boolean all = true;
            for (int k = 0; k < 4 && all; k++) {
                for (int ax = 0; ax < 3 && all; ax++) {
                    double v = local[k][ax] + n[ax] * 0.01;
                    double s = ax == 1 ? p.stretch() : 1;
                    double lo = Math.min(o.from()[ax], o.to()[ax]) * s, hi = Math.max(o.from()[ax], o.to()[ax]) * s;
                    if (v < lo - 1e-3 || v > hi + 1e-3) all = false;
                }
            }
            if (all) return true;
        }
        return false;
    }

    static Mat4 invert(Mat4 f) {
        double[][] m = new double[3][3];
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) m[r][c] = f.get(r, c);
        double det = m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
        double[][] i = new double[3][3];
        i[0][0] = (m[1][1] * m[2][2] - m[1][2] * m[2][1]) / det;
        i[0][1] = (m[0][2] * m[2][1] - m[0][1] * m[2][2]) / det;
        i[0][2] = (m[0][1] * m[1][2] - m[0][2] * m[1][1]) / det;
        i[1][0] = (m[1][2] * m[2][0] - m[1][0] * m[2][2]) / det;
        i[1][1] = (m[0][0] * m[2][2] - m[0][2] * m[2][0]) / det;
        i[1][2] = (m[0][2] * m[1][0] - m[0][0] * m[1][2]) / det;
        i[2][0] = (m[1][0] * m[2][1] - m[1][1] * m[2][0]) / det;
        i[2][1] = (m[0][1] * m[2][0] - m[0][0] * m[2][1]) / det;
        i[2][2] = (m[0][0] * m[1][1] - m[0][1] * m[1][0]) / det;
        double[] t = {f.get(0, 3), f.get(1, 3), f.get(2, 3)};
        double[] rot = new double[9];
        double[] org = new double[3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) rot[r * 3 + c] = i[r][c];
            org[r] = -(i[r][0] * t[0] + i[r][1] * t[1] + i[r][2] * t[2]);
        }
        // Mat4.of takes a row-major rotation and an origin.
        return Mat4.of(rot, org);
    }

    @Test
    void bakedBonesDrawTodaysQuadsLessHiddenFaces() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        StringBuilder report = new StringBuilder();
        for (Map.Entry<String, BodyGenome> en : bodies(pool).entrySet()) {
            BodyGenome g = en.getValue();
            assertNotNull(g, en.getKey());
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            String skin = skin(pool, g);
            // Today's draw against the bake without the mould coat (R6 adds it on purpose; BloomMouldTest covers it).
            BodyBaker.Mould coat = BodyBaker.mould;
            BodyBaker.mould = null;
            BonedBody b;
            try {
                b = BodyBaker.bakeBones(a, g, skin);
            } finally {
                BodyBaker.mould = coat;
            }
            assertEquals(a.bones().size(), b.bones());
            Mat4[] frames = walk(a);
            Map<Integer, float[]> old = today(a, g, skin, frames, false), now = baked(b, frames, b.mesh);
            compare(en.getKey(), a, frames, old, now);
            Map<Integer, float[]> oldBare = today(a, g, skin, frames, true);
            oldBare.keySet().removeAll(old.keySet());
            compare(en.getKey() + " bare", a, frames, oldBare, baked(b, frames, b.bare));
            report.append(String.format("%-22s bones %2d  today %6d v  baked %6d v  (%.0f%% hidden)  bare %d v  fixtures %d specials %d%n",
                    en.getKey(), b.bones(), old.size() * 4, b.vertices, 100.0 * (1 - (double) now.size() / Math.max(1, old.size())),
                    baked(b, frames, b.bare).size() * 4, b.fixtures.size(), b.specials.size()));
        }
        System.out.print(report);
    }

    private static void compare(String name, BodyAssembly.Assembled a, Mat4[] frames, Map<Integer, float[]> old, Map<Integer, float[]> now) {
        for (Map.Entry<Integer, float[]> e : now.entrySet()) {
            float[] o = old.get(e.getKey());
            assertNotNull(o, name + ": a baked quad today doesn't draw " + Integer.toHexString(e.getKey()));
            float[] n = e.getValue();
            for (int k = 0; k < 12; k++) assertEquals(o[k], n[k], 2e-3, name + " corner " + Integer.toHexString(e.getKey()));
            for (int k = 12; k < 16; k++) assertEquals(o[k], n[k], 1e-6, name + " uv " + Integer.toHexString(e.getKey()));
            assertEquals((int) o[16], (int) n[16], name + " colour " + Integer.toHexString(e.getKey()));
            assertEquals(o[17], n[17], name + " glow");
        }
        for (Map.Entry<Integer, float[]> e : old.entrySet()) {
            if (now.containsKey(e.getKey())) continue;
            assertTrue(hiddenInBone(a, frames, e.getKey(), e.getValue()),
                    name + ": a face today draws went missing and isn't hidden in its bone " + Integer.toHexString(e.getKey()));
        }
    }

    @Test
    void fixturesAndSpecialsKeptByBone() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        Map<String, BodyGenome> all = bodies(pool);
        for (String k : List.of("fixtures", "player head")) {
            BodyGenome g = all.get(k);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BonedBody b = BodyBaker.bakeBones(a, g, skin(pool, g));
            int tex = 0, spec = 0;
            for (BodyAssembly.Placed p : a.bones())
                for (BodyPart.Cube c : p.cubes()) {
                    if (FacsimileAtlas.special(c.mat())) spec++;
                    else if (c.textured()) for (String f : FaceUv.FACES) if (c.texOf(f) != null) tex++;
                }
            assertEquals(tex, b.fixtures.size(), k);
            assertEquals(spec, b.specials.size(), k);
            b.fixtures.forEach(f -> assertSame(a.bones().get(f.bone()).cubes().get(f.cubeIndex()), f.cube()));
            b.fixtures.forEach(f -> assertEquals(f.bone(), f.part()));
        }
        BodyGenome h = all.get("player head");
        BonedBody b = BodyBaker.bakeBones(BodyAssembly.assemble(pool, h), h, skin(pool, h));
        int bare = 0;
        for (BakedMesh m : b.bare) bare += m.quads;
        assertTrue(bare > 0, "a bare borrowed head draws its skin");
    }

    @Test
    void carvingDropsReplacedCubesAndAddsItsQuads() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        BodyGenome g = BloomBodies.genome(BakeMeshTest.KINDS[1].stamp(7));
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        BonedBody b = BodyBaker.bakeBones(a, g, skin(pool, g));
        int bone = 0;
        for (int i = 0; i < b.bones(); i++) if (a.bones().get(i).cubes().size() > a.bones().get(bone).cubes().size()) bone = i;
        boolean[] replaced = new boolean[a.bones().get(bone).cubes().size()];
        replaced[0] = true;
        BonedBody.CarvedQuad skinQ = new BonedBody.CarvedQuad(new float[]{0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0},
                new float[]{0, 0, 0, 0.1f, 0.1f, 0.1f, 0.1f, 0}, "skin", 0.5f, 5);
        BonedBody.CarvedQuad glowQ = new BonedBody.CarvedQuad(new float[]{0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0},
                new float[]{0, 0, 0, 0.1f, 0.1f, 0.1f, 0.1f, 0}, "glow", 1f, 4);
        BakedMesh m = b.carved(bone, replaced, List.of(skinQ, glowQ));
        int kept = 0;
        for (int q = 0; q < b.mesh[bone].quads; q++) if (((b.mesh[bone].src[q] >> 3) & 0x1FFF) != 0) kept++;
        // Every face the cubes left drew before is still drawn, plus any the carved-away cube used to hide.
        assertTrue(m.quads >= kept + 2, "kept faces lost");
        java.util.Set<Integer> now = new java.util.HashSet<>();
        for (int q = 2; q < m.quads; q++) {
            assertNotEquals(0, (m.src[q] >> 3) & 0x1FFF, "a replaced cube still drawn");
            now.add(m.src[q]);
        }
        for (int q = 0; q < b.mesh[bone].quads; q++)
            if (((b.mesh[bone].src[q] >> 3) & 0x1FFF) != 0) assertTrue(now.contains(b.mesh[bone].src[q]), "a kept face went missing");
        assertEquals(0x808080, m.rgb(0), "skin carved quad keeps only its shade");
        assertTrue((m.flags[0] & BakedMesh.SKIN) != 0);
        assertEquals(1f, m.q[2], "+z face normal");
        assertEquals((float) a.bones().get(bone).stretch(), m.q[3 + 5 + 1], 1e-6f, "carved y stretched with its bone");
        assertTrue(m.glow(1));
        assertEquals(0, m.face(1), "-z is north");
    }

    @Test
    void emitterTintsSkinApartAndAllocatesNothing() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        BodyGenome g = BloomBodies.genome(BakeMeshTest.KINDS[0].stamp(7));
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        BonedBody b = BodyBaker.bakeBones(a, g, skin(pool, g));
        float[] m = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, n = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        List<float[]> seen = new ArrayList<>();
        int[] count = {0};
        float sr = 0.2f, sg = 0.3f, sb = 0.4f;
        BakedMesh mesh = null;
        for (BakedMesh x : b.mesh) if (mesh == null || x.quads > mesh.quads) mesh = x;
        BakedMesh fm = mesh;
        com.jams.relicforge.core.crowd.BodyEmitter.VertexSink sink = (x, y, z, r, gg, bb, al, u, v, ov, lt, nx, ny, nz) -> {
            int q = count[0]++ / 4;
            int rgb = fm.rgb(q);
            boolean skin = (fm.flags[q] & BakedMesh.SKIN) != 0;
            assertEquals(((rgb >> 16) & 255) / 255f * (skin ? sr : 1), r, 1e-5f);
            assertEquals((rgb & 255) / 255f * (skin ? sb : 1), bb, 1e-5f);
            assertEquals(fm.glow(q) ? BonedEmitter.FULL_BRIGHT : 7, lt);
        };
        assertEquals(mesh.vertices(), BonedEmitter.mesh(sink, mesh, m, n, 7, 3, 1, 1, 1, 1, sr, sg, sb));
        com.jams.relicforge.core.crowd.BodyEmitter.VertexSink nul = (x, y, z, r, gg, bb, al, u, v, ov, lt, nx, ny, nz) -> { };
        com.sun.management.ThreadMXBean t = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 2000; i++) for (BakedMesh x : b.mesh) BonedEmitter.mesh(nul, x, m, n, 7, 3, 1, 1, 1, 1, sr, sg, sb);
        long before = t.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 200; i++) for (BakedMesh x : b.mesh) BonedEmitter.mesh(nul, x, m, n, 7, 3, 1, 1, 1, 1, sr, sg, sb);
        // (the for-each over an array and the static calls allocate nothing; the probe call itself may take a few bytes)
        assertTrue(t.getCurrentThreadAllocatedBytes() - before < 512, "emitting allocates");
    }
}
