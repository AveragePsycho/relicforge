package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.bake.Posture;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework R3: mid and far meshes made from the full body (budgets, shape, colour), the far figure path, the
 * mould hook, and per-seed postures.
 */
class BakeLodTest {
    private static BakedBody bake(long seed) throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        return BodyBaker.bake(a, g, skin, true);
    }

    /** Boxes in a mid or far part mesh (quads carry {@code box << 3 | face}). */
    private static int boxes(BakedMesh m) {
        Set<Integer> s = new HashSet<>();
        for (int q = 0; q < m.quads; q++) s.add((m.src[q] >>> 3) & 0x1FFF);
        return s.size();
    }

    @Test
    void everyStrainAndStageKeepsTheBudgets() throws IOException {
        for (BloomStrain st : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                for (int r = 0; r < 3; r++) {
                    BakedBody b = bake(new BloomKind(st, stage, r % 2).stamp(r * 131L + 5));
                    int farBoxes = 0;
                    for (int p = 0; p < b.parts; p++) {
                        int n = boxes(b.far[p]);
                        assertTrue(n <= BodyBaker.FAR_BOXES, st + " far boxes on part " + p + ": " + n);
                        farBoxes += n;
                        if (b.full[p].quads > 0) assertTrue(b.mid[p].quads > 0, st + " part " + p + " vanished at mid");
                    }
                    // Mid is under 400 and 70% of full, or the body draws its full mesh there.
                    if (b.mid != b.full) {
                        assertTrue(b.vertsMid <= BodyBaker.MID_VERTS, st + " " + stage + " mid " + b.vertsMid);
                        assertTrue(b.vertsMid <= b.vertsFull * BodyBaker.MID_SHARE, st + " " + stage + " mid " + b.vertsMid + " full " + b.vertsFull);
                    }
                    assertTrue(farBoxes <= BodyBaker.FAR_BODY_BOXES, st + " " + stage + " far boxes " + farBoxes);
                    // Drawn with three camera faces a box at most.
                    assertTrue(farBoxes * 3 * 4 <= 200, st + " " + stage + " far drawn " + farBoxes * 12);
                    assertEquals(11, b.parts, "posture and LODs never change the parts");
                }
            }
        }
    }

    @Test
    void midAndFarKeepTheBodysShapeAndPlace() throws IOException {
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            for (int p = 0; p < b.parts; p++) {
                float[] f = b.full[p].box;
                if (b.full[p].quads == 0) continue;
                for (BakedMesh m : new BakedMesh[]{b.mid[p], b.far[p]}) {
                    if (m.quads == 0) continue;
                    float slack = m == b.mid[p] ? 1.01f : 2.01f;
                    for (int a = 0; a < 3; a++) {
                        assertTrue(m.box[a] >= f[a] - slack && m.box[3 + a] <= f[3 + a] + slack,
                                r.kind().key() + " part " + p + " lod pokes out of the body on axis " + a);
                    }
                }
                // Mid keeps most of every part's extent: growths, wear and limbs included (one-pixel strands may go).
                for (int a = 0; a < 3; a++) {
                    float full = f[3 + a] - f[a], mid = b.mid[p].box[3 + a] - b.mid[p].box[a];
                    assertTrue(mid >= full * 0.5f - 1, r.kind().key() + " part " + p + " mid lost its extent on axis " + a
                            + ": " + mid + " of " + full);
                }
            }
        }
    }

    @Test
    void lodColoursAreTheBodysColours() throws IOException {
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            for (BakedMesh[] level : new BakedMesh[][]{b.far}) {
                for (BakedMesh m : level) {
                    for (int q = 0; q < m.quads; q++) {
                        int o = q * BakedMesh.STRIDE;
                        assertEquals(BodyBaker.WHITE_U, m.q[o + 3 + 3], "flat faces sample the white texel");
                        assertEquals(BodyBaker.WHITE_V, m.q[o + 3 + 4]);
                    }
                }
            }
            // The body's overall colour survives: mid and far area-weighted means near the full mesh's drawn mean.
            // (Mid is the full mesh's own boxes and texels.)
            double[] full = mean(b.full, true), far = mean(b.far, false);
            for (int c = 0; c < 3; c++) assertEquals(full[c], far[c], 50, r.kind().key() + " far colour channel " + c);
        }
    }

    /** Area-weighted mean colour of a level (textured: atlas texels times the quad colour; flat: the quad colour). */
    private static double[] mean(BakedMesh[] level, boolean textured) throws IOException {
        java.awt.image.BufferedImage atlas = textured ? javax.imageio.ImageIO.read(
                java.nio.file.Path.of("src/main/resources/assets/relicforge/textures/entity/facsimile.png").toFile()) : null;
        double[] s = new double[4];
        for (BakedMesh m : level) {
            for (int q = 0; q < m.quads; q++) {
                int o = q * BakedMesh.STRIDE;
                double ux = m.q[o + 18] - m.q[o + 3], uy = m.q[o + 19] - m.q[o + 4], uz = m.q[o + 20] - m.q[o + 5];
                double vx = m.q[o + 8] - m.q[o + 3], vy = m.q[o + 9] - m.q[o + 4], vz = m.q[o + 10] - m.q[o + 5];
                double area = Math.sqrt(ux * ux + uy * uy + uz * uz) * Math.sqrt(vx * vx + vy * vy + vz * vz);
                int rgb = m.rgb(q);
                double r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
                if (textured) {
                    // The texel in the middle of the quad's texture rectangle stands for it.
                    float u = (m.q[o + 6] + m.q[o + 16]) / 2, v = (m.q[o + 7] + m.q[o + 17]) / 2;
                    int t = atlas.getRGB(Math.min(511, (int) (u * 512)), Math.min(511, (int) (v * 512)));
                    if ((t >>> 24) < 128) continue;
                    r *= ((t >> 16) & 255) / 255.0;
                    g *= ((t >> 8) & 255) / 255.0;
                    bl *= (t & 255) / 255.0;
                }
                s[0] += r * area;
                s[1] += g * area;
                s[2] += bl * area;
                s[3] += area;
            }
        }
        return new double[]{s[0] / s[3], s[1] / s[3], s[2] / s[3]};
    }

    @Test
    void farBoxesAreTheFarMeshStanding() throws IOException {
        long seed = BakeMeshTest.KINDS[5].stamp(11);
        BakedBody b = bake(seed);
        BakedMesh fig = BakedBody.farBoxes(BakeMeshTest.pool(), seed);
        assertEquals(b.vertsFar, fig.vertices());
        Set<Integer> want = new HashSet<>(), got = new HashSet<>();
        for (BakedMesh m : b.far) for (int q = 0; q < m.quads; q++) want.add(m.rgb(q));
        for (int q = 0; q < fig.quads; q++) got.add(fig.rgb(q));
        assertEquals(want, got);
        // Blocks, feet near 0, about the body's height.
        assertTrue(fig.box[1] > -0.3f && fig.box[1] < 0.3f, "feet at 0: " + fig.box[1]);
        assertTrue(fig.box[4] > b.height * 0.6f && fig.box[4] < b.height * 1.4f, "height " + fig.box[4] + " of " + b.height);
    }

    @Test
    void mouldHookLaysPatchesOverTheFullMeshAndTintsTheLods() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[0], 7);
        // The torso's first visible full quad: cover its face with the dark mould-ish texel block.
        BakedBody plain = r.baked();
        int torso = plain.part(BakedBody.TORSO);
        int src = plain.full[torso].src[0];
        int bone = src >>> 16, cube = (src >>> 3) & 0x1FFF, face = src & 7;
        float u0 = 160 / 512f, v0 = 64 / 512f, u1 = 176 / 512f, v1 = 80 / 512f;   // "dark"
        BodyBaker.Mould before = BodyBaker.mould;
        BodyBaker.mould = (body, g) -> new BodyBaker.Coat(List.of(new BodyBaker.Rect(bone, cube, face, 0, 0, 1, 1, u0, v0, u1, v1)),
                List.of());
        try {
            BakedBody b = BodyBaker.bake(r.body(), r.g(), r.skin(), true, null);
            BakedMesh m = b.full[torso];
            int mould = -1;
            for (int q = 0; q < m.quads; q++) if ((m.flags[q] & BakedMesh.MOULD) != 0) mould = q;
            assertTrue(mould >= 0, "a mould quad");
            assertEquals(src, m.src[mould], "carries its cube's src");
            assertEquals(plain.full[torso].quads + 1, m.quads);
            // Lifted 0.15 px along the face's normal from the face under it.
            int o = mould * BakedMesh.STRIDE, base = 0;
            double lift = 0;
            for (int a = 0; a < 3; a++) lift += (m.q[o + 3 + a] - plain.full[torso].q[base + 3 + a]) * m.q[o + a];
            assertEquals(0.15, lift, 1e-3);
            assertFalse(java.util.Arrays.equals(mean(plain.far, false), mean(b.far, false)), "mould tints far");
            // A 16 px rect is large enough for mid (unless the body draws its full mesh there).
            int midMould = 0;
            for (int q = 0; q < b.mid[torso].quads; q++) if ((b.mid[torso].flags[q] & BakedMesh.MOULD) != 0) midMould++;
            assertEquals(1, midMould, "mid keeps the large rect");
        } finally {
            BodyBaker.mould = before;   // the real mould pass for later tests (BloomVertBudgetTest)
        }
    }

    @Test
    void posturesFollowStrainAndStage() {
        for (BloomStrain st : BloomStrain.values()) {
            int[] seen = new int[Posture.COUNT];
            Set<Integer> swings = new HashSet<>();
            int[] arms = new int[Posture.CARRIAGES];
            for (int i = 0; i < 900; i++) {
                long seed = new BloomKind(st, 1 + i % 3, 0).stamp(i * 7919L);
                Posture.Pick p = Posture.of(seed);
                assertEquals(p, Posture.of(seed), "a seed always stands the same");
                seen[p.kind()]++;
                swings.add(p.swing());
                assertTrue(p.swingScale() >= 0.7f - 1e-6 && p.swingScale() <= 1.15f + 1e-6);
                assertTrue(p.stride() >= -1 && p.stride() <= 8);
                assertTrue(p.amount() >= 0.85f - 1e-6 && p.amount() <= 1.15f + 1e-6);
                arms[p.arms()]++;
            }
            int kinds = 0;
            for (int n : seen) if (n > 0) kinds++;
            assertTrue(kinds >= 4, st + " has " + kinds + " postures");
            assertEquals(Posture.SWINGS, swings.size());
            if (st == BloomStrain.WARD) {
                assertEquals(0, seen[Posture.UPRIGHT], "a Ward never stands upright");
                assertEquals(0, seen[Posture.HEAD_BACK]);
            }
            if (st == BloomStrain.BLIND) assertEquals(0, seen[Posture.HEAD_HANG], "the Blind carry the head up");
            for (int c = 0; c < Posture.CARRIAGES; c++) assertTrue(arms[c] > 0, st + " never holds its arms " + Posture.CARRIAGE_NAMES[c]);
            assertTrue(arms[Posture.ARMS_FORWARD] < 900 / 4, st + ": both arms forward is the minority, " + arms[Posture.ARMS_FORWARD]);
        }
    }

    @Test
    void postureTurnsRestAndScalesTheArmSwing() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[3], 7);
        BakedBody plain = r.baked();
        Posture.Pick pick = new Posture.Pick(Posture.HUNCH, 1, 1f, 0, 2f, Posture.ARMS_HANG);
        BakedBody b = BodyBaker.bake(r.body(), r.g(), r.skin(), false, pick);
        float[] stand = plain.restRot.clone();
        for (int i = 0; i < stand.length; i++) stand[i] += plain.clips.base[i];
        float[] o = Posture.offsets(pick, b.role, stand);
        for (int i = 0; i < o.length; i++) assertEquals(plain.restRot[i] + o[i], b.restRot[i], 1e-5f);
        int arm = b.part(BakedBody.ARM_UPPER_L);
        float s = pick.swingScale();
        for (int f = 0; f < ClipSet.FRAMES; f++) {
            for (int a = 0; a < 3; a++) {
                float base = plain.clips.base[arm * 3 + a];
                assertEquals(base + (plain.clips.offset(ClipSet.WALK, f, arm, a) - base) * s, b.clips.offset(ClipSet.WALK, f, arm, a), 1e-4f);
            }
        }
        // Other clips and parts are the rig's own.
        int head = b.headPart;
        assertEquals(plain.clips.offset(ClipSet.WALK, 3, head, 0), b.clips.offset(ClipSet.WALK, 3, head, 0));
        assertEquals(plain.clips.offset(ClipSet.LUNGE, 3, arm, 0), b.clips.offset(ClipSet.LUNGE, 3, arm, 0));
    }

    /** Trunk lean from upright and each upper arm's angle forward of hanging, in the world, at rest (degrees). */
    private static float[] stance(BakedBody b) {
        float lean = 0;
        for (int p = 0; p < b.parts; p++) if (b.role[p] == BakedBody.TORSO || b.role[p] == BakedBody.CHEST) lean -= b.restRot[p * 3];
        float l = -lean + b.restRot[b.part(BakedBody.ARM_UPPER_L) * 3], rr = -lean + b.restRot[b.part(BakedBody.ARM_UPPER_R) * 3];
        return new float[]{lean, l, rr};
    }

    @Test
    void posturesReadApartAndArmsHangOrReach() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[3], 7);
        for (int arms = 0; arms < Posture.CARRIAGES; arms++) {
            BakedBody hunch = BodyBaker.bake(r.body(), r.g(), r.skin(), false, new Posture.Pick(Posture.HUNCH, 1, 0.85f, 0, 0, arms));
            BakedBody upright = BodyBaker.bake(r.body(), r.g(), r.skin(), false, new Posture.Pick(Posture.UPRIGHT, 1, 1.15f, 0, 0, arms));
            float[] h = stance(hunch), u = stance(upright);
            assertTrue(h[0] >= 25 - 1e-3, "a hunch leans 25 or more: " + h[0]);
            assertTrue(u[0] >= -1e-3 && u[0] <= 5 + 1e-3, "upright stands within 5: " + u[0]);
            // The carriage is aimed in the world, whatever the trunk does.
            assertEquals(h[1], u[1], 1e-3f);
            assertEquals(h[2], u[2], 1e-3f);
            if (arms == Posture.ARMS_HANG) assertTrue(h[1] < 15 && h[2] < 15, "hanging arms hang");
            if (arms == Posture.ARMS_FORWARD) assertTrue(h[1] > 60 && h[2] > 60, "forward arms reach");
            if (arms == Posture.ARMS_ONE_FORWARD) assertTrue(h[1] > 60 && h[2] < 15, "side +1 reaches with the left arm");
        }
    }

    @Test
    void lungeAndGrabReachAsAuthoredWithHangingArms() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[3], 7);
        BakedBody plain = BodyBaker.bake(r.body(), r.g(), r.skin(), false, null);
        BakedBody hang = BodyBaker.bake(r.body(), r.g(), r.skin(), false, new Posture.Pick(Posture.HUNCH, 1, 1f, 3, 0, Posture.ARMS_HANG));
        float[] a = new float[plain.parts * 12], b = new float[plain.parts * 12];
        int[] arms = {hang.part(BakedBody.ARM_UPPER_L), hang.part(BakedBody.ARM_LOWER_L), hang.part(BakedBody.ARM_UPPER_R), hang.part(BakedBody.ARM_LOWER_R)};
        for (int clip : new int[]{ClipSet.LUNGE, ClipSet.GRAB}) {
            for (float ph : new float[]{0.3f, 0.5f, 0.8f}) {
                Pose.compute(plain, plain.clips, ClipSet.WALK, 0.2f, ClipSet.IDLE_STAND, 0, 0, clip, ph, 1f, 0, 0, a);
                Pose.compute(hang, hang.clips, ClipSet.WALK, 0.2f, ClipSet.IDLE_STAND, 0, 0, clip, ph, 1f, 0, 0, b);
                // Each arm part turns against its parent exactly as the rig's own arms do (the hunch is the trunk's).
                for (int p : arms) assertArrayEquals(local(plain, a, p), local(hang, b, p), 0.02f, ClipSet.NAMES[clip] + " part " + p);
            }
        }
        // At rest the arms hang instead.
        Pose.compute(plain, plain.clips, ClipSet.IDLE_STAND, 0, ClipSet.IDLE_STAND, 0, 0, -1, 0, 0, 0, 0, a);
        Pose.compute(hang, hang.clips, ClipSet.IDLE_STAND, 0, ClipSet.IDLE_STAND, 0, 0, -1, 0, 0, 0, 0, b);
        float[] x = local(plain, a, arms[0]), y = local(hang, b, arms[0]);
        assertTrue(Math.abs(x[4] - y[4]) > 0.2f, "the carriage shows at rest");
    }

    @Test
    void idlesKeepEachBodysOwnPosture() throws IOException {
        // Jams's playtest 2026-12-19: every resting body bent over the same way, arms swung behind (the slump idle laid
        // 30 degrees and dropped arms on top of the postures). Standing idles may only add a little to a posture.
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[3], 7);
        int[] idles = {ClipSet.IDLE_STAND, ClipSet.IDLE_SWAY, ClipSet.IDLE_SLUMP, ClipSet.IDLE_LEAN, ClipSet.TWITCH_HEAD, ClipSet.TWITCH_ARM};
        for (int kind = 0; kind < Posture.COUNT; kind++) {
            for (int arms = 0; arms < Posture.CARRIAGES; arms++) {
                BakedBody b = BodyBaker.bake(r.body(), r.g(), r.skin(), false, new Posture.Pick(kind, 1, 1f, 3, 1, arms));
                float[] w = new float[b.parts * 12];
                int ch = b.part(BakedBody.CHEST);
                Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, w);
                float own = trunkAngle(w, ch);
                for (int clip : idles) {
                    for (int f = 0; f < ClipSet.FRAMES; f++) {
                        Pose.compute(b, b.clips, clip, f / (float) ClipSet.FRAMES, w);
                        String at = Posture.NAMES[kind] + "/" + Posture.CARRIAGE_NAMES[arms] + " " + ClipSet.NAMES[clip] + " " + f;
                        assertEquals(own, trunkAngle(w, ch), 12, at + ": trunk");
                        for (byte arm : new byte[]{BakedBody.ARM_UPPER_L, BakedBody.ARM_UPPER_R}) {
                            int p = b.part(arm);
                            float fwd = (float) Math.toDegrees(Math.atan2(w[p * 12 + 9], w[p * 12 + 5]));
                            assertTrue(fwd > -20, at + ": arm swung behind the body, " + fwd);
                        }
                    }
                }
            }
        }
    }

    @Test
    void noIdleFoldsABodyOver() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        // Perf review 2026-12-19: every strain, stage and posture, every idle at every phase: the trunk leans under 45
        // degrees from upright, the head under 45 either way.
        int[] idles = {ClipSet.IDLE_STAND, ClipSet.IDLE_SWAY, ClipSet.IDLE_SLUMP, ClipSet.IDLE_LEAN, ClipSet.TWITCH_HEAD, ClipSet.TWITCH_ARM};
        for (BloomStrain st : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                long seed = new BloomKind(st, stage, 0).stamp(stage * 131L + 5);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                for (int kind = 0; kind < Posture.COUNT; kind++) {
                    Posture.Pick pick = new Posture.Pick(kind, kind % 2 == 0 ? 1 : -1, 1.15f, 3, 1, kind % Posture.CARRIAGES);
                    BakedBody b = BodyBaker.bake(body, g, skin, false, pick);
                    float[] w = new float[b.parts * 12];
                    int ch = b.part(BakedBody.CHEST) >= 0 ? b.part(BakedBody.CHEST) : b.part(BakedBody.TORSO);
                    for (int clip : idles) {
                        // The slump is never a hunched or head-hanging seed's rest idle.
                        if (clip == ClipSet.IDLE_SLUMP && (kind == Posture.HUNCH || kind == Posture.HEAD_HANG)) continue;
                        for (int f = 0; f < ClipSet.FRAMES; f++) {
                            Pose.compute(b, b.clips, clip, f / (float) ClipSet.FRAMES, w);
                            String at = st + " " + stage + " " + Posture.NAMES[kind] + " " + ClipSet.NAMES[clip] + " " + f;
                            float trunk = trunkAngle(w, ch), head = trunkAngle(w, b.headPart);
                            assertTrue(trunk < 45, at + ": trunk " + trunk);
                            assertTrue(Math.abs(head) < 45, at + ": head " + head);
                        }
                    }
                }
            }
        }
    }

    @Test
    void backsCurveAndNeverHinge() throws IOException {
        // Jams's playtest 2026-12-20: an upright two-part back stuck its tailbone out (chest turned back over hips still
        // leaning) and a hunch folded at the waist like a hinge. At rest: the chest bends at most BEND_MAX over the hips
        // and an upright body stands straight at the hips too. With every clip on top, at every phase: the chest bends
        // under 45 over the hips and the trunk leans under 60 (but for clips on hands or the ground: TrunkRoom.grounded).
        BodyPool pool = BakeMeshTest.pool();
        for (BloomStrain st : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                long seed = new BloomKind(st, stage, 0).stamp(stage * 131L + 5);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                for (int kind = 0; kind < Posture.COUNT; kind++) {
                    BakedBody b = BodyBaker.bake(body, g, skin, false, new Posture.Pick(kind, 1, 1.15f, 3, 1, kind % Posture.CARRIAGES));
                    float[] w = new float[b.parts * 12];
                    int ch = b.part(BakedBody.CHEST), to = b.part(BakedBody.TORSO);
                    String who = st + " " + stage + " " + Posture.NAMES[kind];
                    float hips = -b.restRot[to * 3], chest = hips - b.restRot[ch * 3];
                    assertTrue(chest - hips <= Posture.BEND_MAX + 1e-3 && chest - hips >= -5, who + ": rest bend " + (chest - hips));
                    if (kind == Posture.UPRIGHT) assertTrue(hips <= 5 + 1e-3 && Math.abs(chest - hips) <= 1e-3, who + ": upright hips " + hips + " chest " + chest);
                    if (kind == Posture.HUNCH) assertTrue(hips >= 0.3f * chest, who + ": a hunch curves, hips " + hips + " chest " + chest);
                    for (int clip = 0; clip < ClipSet.COUNT; clip++) {
                        if (com.jams.relicforge.core.bake.TrunkRoom.grounded(clip)) continue;
                        for (int f = 0; f < ClipSet.FRAMES; f++) {
                            Pose.compute(b, b.clips, clip, f / (float) ClipSet.FRAMES, w);
                            float tc = trunkAngle(w, ch), tt = trunkAngle(w, to);
                            String at = who + " " + ClipSet.NAMES[clip] + " " + f;
                            assertTrue(Math.abs(tc - tt) < 45, at + ": chest over hips " + (tc - tt));
                            assertTrue(tc < 60, at + ": trunk " + tc);
                        }
                    }
                }
            }
        }
    }

    @Test
    void restIdlesAreMixedAndNeverSlumpAHunch() {
        int[] seen = new int[ClipSet.COUNT];
        for (int i = 0; i < 2000; i++) {
            long seed = new BloomKind(BloomStrain.values()[i % 6], 1 + i % 3, 0).stamp(i * 7919L);
            int idle = Posture.restIdle(seed), kind = Posture.of(seed).kind();
            seen[idle]++;
            if (kind == Posture.HUNCH || kind == Posture.HEAD_HANG) assertNotEquals(ClipSet.IDLE_SLUMP, idle);
        }
        for (int c : new int[]{ClipSet.IDLE_STAND, ClipSet.IDLE_SWAY, ClipSet.IDLE_LEAN, ClipSet.IDLE_SLUMP})
            assertTrue(seen[c] > 2000 / 8, ClipSet.NAMES[c] + " " + seen[c]);
        assertTrue(seen[ClipSet.IDLE_SLUMP] < 2000 / 4, "slump " + seen[ClipSet.IDLE_SLUMP]);
    }

    /** How far a part's up axis leans forward of upright, degrees. */
    private static float trunkAngle(float[] w, int p) {
        return (float) Math.toDegrees(Math.atan2(-w[p * 12 + 9], w[p * 12 + 5]));
    }

    /** A part's rotation against its parent's (3x3 row-major). */
    private static float[] local(BakedBody body, float[] w, int p) {
        int q = body.parent[p];
        float[] r = new float[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) {
                float v = 0;
                for (int k = 0; k < 3; k++) v += w[q * 12 + k * 4 + i] * w[p * 12 + k * 4 + j];
                r[i * 3 + j] = v;
            }
        return r;
    }
}
