package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.HandRig;
import com.jams.relicforge.core.facsimile.LimbIK;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Hands that use the world (bracing, never through the ground), and step 3 of the footwork: waves, bends, gaits, the three-bone solve. */
class ReachTest {

    /** A world of solid unit blocks, felt the way the entity feels the real one. */
    interface Solid {
        boolean at(int x, int y, int z);
    }

    static LimbRig.Ground voxels(Solid solid) {
        return new LimbRig.Ground() {
            @Override
            public double surface(double x, double z, double nearY) {
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                if (solid.at(bx, (int) Math.floor(nearY + 1.1), bz)) return Double.NaN; // starts inside: like the real clip
                for (int y = (int) Math.floor(nearY + 1.1); y >= (int) Math.floor(nearY - 3); y--) {
                    if (solid.at(bx, y, bz)) return y + 1;
                }
                return Double.NaN;
            }

            @Override
            public double[] cast(double x0, double y0, double z0, double x1, double y1, double z1) {
                double[] p = {x0, y0, z0}, d = {x1 - x0, y1 - y0, z1 - z0};
                int[] b = {(int) Math.floor(x0), (int) Math.floor(y0), (int) Math.floor(z0)};
                if (solid.at(b[0], b[1], b[2])) return null;
                int[] step = new int[3];
                double[] tMax = new double[3], tDelta = new double[3];
                for (int k = 0; k < 3; k++) {
                    step[k] = d[k] > 0 ? 1 : d[k] < 0 ? -1 : 0;
                    tDelta[k] = step[k] == 0 ? Double.MAX_VALUE : Math.abs(1 / d[k]);
                    double edge = step[k] > 0 ? b[k] + 1 : b[k];
                    tMax[k] = step[k] == 0 ? Double.MAX_VALUE : (edge - p[k]) / d[k];
                }
                while (true) {
                    int k = tMax[0] < tMax[1] ? (tMax[0] < tMax[2] ? 0 : 2) : (tMax[1] < tMax[2] ? 1 : 2);
                    double t = tMax[k];
                    if (t > 1) return null;
                    b[k] += step[k];
                    tMax[k] += tDelta[k];
                    if (solid.at(b[0], b[1], b[2])) {
                        double[] n = new double[3];
                        n[k] = -step[k];
                        return new double[]{p[0] + d[0] * t, p[1] + d[1] * t, p[2] + d[2] * t, n[0], n[1], n[2]};
                    }
                }
            }
        };
    }

    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static BodyGenome biped(String plan, String arms, long seed) {
        return new BodyGenome(seed, plan, "slender", 1, "blank", arms, arms, "human", "human", List.of(),
                "waxy", "offbeat", List.of("stare"), 1.0, 0xFFFFFF);
    }

    /** Runs a body along +Z (it faces that way at yaw 0) and hands back what happened to its hands. */
    private record Run(int ticks, int braced, int transfers, int reachedChecks, int reachedMisses, int behind) {}

    private static Run walk(BodyPool pool, BodyGenome g, LimbRig.Ground world, double speed, int ticks, boolean busy) {
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        BodyPose.Rigging r = BodyPose.Rigging.build(body);
        HandRig hands = r.hands();
        assertNotNull(hands, "a biped has free hands");
        double z = 0;
        int braced = 0, transfers = 0, checks = 0, misses = 0, behind = 0;
        double[][] last = new double[hands.size()][];
        boolean[] moving = new boolean[hands.size()];
        for (int t = 0; t < ticks; t++) {
            z += speed;
            BodyFrame f = new BodyFrame(0, 0, z, 0, g.scale());
            r.rig().tick(f, 0, speed, true, false, g.gait(), world);
            double lift = r.rig().fit(1f, f).dy() * g.scale() / 16;
            hands.tick(f, lift, 0, speed, busy, false, world);
            Mat4[] frames = BodyPose.pose(body, null, r, f, 1f);
            for (int i = 0; i < hands.size(); i++) {
                if (!hands.braced(i)) {
                    last[i] = null;
                    moving[i] = false;
                    continue;
                }
                braced++;
                double[] at = hands.hand(i, 1f);
                boolean shifting = last[i] != null && dist(at, last[i]) > 0.02;
                if (shifting && !moving[i]) transfers++;
                moving[i] = shifting;
                last[i] = at;
                if (hands.weight(i, 1f) < 1) continue;
                BodyLimbs.Limb arm = hands.arms().get(i);
                double[] wrist = frames[arm.chain()[arm.chain().length - 1]].origin();
                double[] want = f.toBody(at[0], at[1], at[2]);
                checks++;
                if (dist(wrist, want) > 0.5) misses++;
                // Never trailing behind its shoulder, where the arm would run back through its body.
                if (want[2] > arm.hip()[2]) behind++;
            }
        }
        return new Run(ticks * hands.size(), braced, transfers, checks, misses, behind);
    }

    @Test
    void inATunnelHandsBraceOnTheWallsAndWalkAlongThem() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        // Floor below y 0, walls either side of a corridor two blocks wide.
        LimbRig.Ground tunnel = voxels((x, y, z) -> y < 0 || x <= -2 || x >= 1);
        LimbRig.Ground open = voxels((x, y, z) -> y < 0);
        for (String plan : new String[]{"upright", "hunched"}) {
            for (String arms : new String[]{"gaunt", "extra_joint", "bone_arm"}) {
                BodyGenome g = biped(plan, arms, 3);
                Run in = walk(pool, g, tunnel, 0.1, 80, false);
                assertEquals(0, in.behind(), plan + "/" + arms + ": braced hands stay in front of the shoulders " + in);
                for (double speed : new double[]{0.05, 0.13, 0.16}) {
                    // Against one wall, close by: walking, then hurrying.
                    Run one = walk(pool, g, voxels((x, y, z) -> y < 0 || x <= -3 || x >= 1), speed, 80, false);
                    assertTrue(one.braced() > one.ticks() * 0.4, plan + "/" + arms + " at " + speed + ": one hand on the wall " + one);
                    assertTrue(one.behind() <= one.reachedChecks() / 8, plan + "/" + arms + " at " + speed + ": hands kept ahead " + one);
                }
                assertTrue(in.braced() > in.ticks() * 0.5, plan + "/" + arms + ": hands on the walls most of the way " + in);
                assertTrue(in.transfers() >= 2, plan + "/" + arms + ": it moves its hands along as it goes " + in);
                assertTrue(in.reachedChecks() > in.braced() / 2, plan + "/" + arms + ": mostly fully braced " + in);
                assertTrue(in.reachedMisses() <= Math.max(1, in.reachedChecks() / 20), plan + "/" + arms + ": the hands get to where they're braced " + in);
                Run out = walk(pool, g, open, 0.1, 80, false);
                assertEquals(0, out.braced(), plan + "/" + arms + ": nothing to brace on out in the open");
                Run swinging = walk(pool, g, tunnel, 0.1, 40, true);
                assertEquals(0, swinging.braced(), plan + "/" + arms + ": busy hands don't brace");
            }
        }
    }

    @Test
    void underALowCeilingHandsPressUpOnIt() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = biped("upright", "gaunt", 4);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        double top = body.heightBlocks();
        int ceiling = (int) Math.ceil(top + 0.05);
        LimbRig.Ground low = voxels((x, y, z) -> y < 0 || y >= ceiling);
        BodyPose.Rigging r = BodyPose.Rigging.build(body);
        HandRig hands = r.hands();
        BodyFrame f = new BodyFrame(0.5, 0, 0.5, 0, 1);
        for (int t = 0; t < 12; t++) {
            r.rig().tick(f, 0, 0, true, false, g.gait(), low);
            hands.tick(f, 0, 0, 0, false, false, low);
        }
        boolean up = false;
        for (int i = 0; i < hands.size(); i++) {
            double[] at = hands.hand(i, 1f);
            if (hands.braced(i) && at != null && at[1] > top * 0.6) up = true;
        }
        assertTrue(up, "a hand up on the ceiling " + top + " / " + ceiling);
    }

    @Test
    void swingingHandsNeverSinkIntoTheGround() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        // The hands feel ground raised to about hand height (the feet walk on flat ground below: only
        // the hands are being tested), climbing in little steps along the way, so a hand swung forward
        // meets higher ground than it hangs over.
        int found = 0, lifted = 0;
        for (long seed = 0; seed < 200 && found < 25; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            if (!body.family().equals("biped")) continue;
            BodyPose.Rigging r = BodyPose.Rigging.build(body);
            if (r.hands() == null) continue;
            found++;
            double rise = Math.max(0.3, body.heightBlocks() * 0.3);
            LimbRig.Ground trench = new LimbRig.Ground() {
                @Override
                public double surface(double x, double z, double nearY) {
                    return rise + Math.floor(z * 2) / 2 * 0.06;
                }
            };
            double z = 0;
            for (int t = 0; t < 60; t++) {
                z += 0.12;
                BodyFrame f = new BodyFrame(0, 0, z, 0, g.scale());
                r.rig().tick(f, 0, 0.12, true, false, g.gait(), (x, zz, near) -> 0);
                r.hands().tick(f, 0, 0, 0.12, false, false, trench);
                double[][] anim = BodyAnimator.pose(body, new BodyAnimator.Input(t * 0.6f, 1f, t, 0, 0, false, false,
                        t % 20 > 14, t % 30 > 20, (t % 11) / 11f, seed, g.gait(), false));
                Mat4[] frames = BodyPose.pose(body, anim, r, f, 1f);
                Mat4[] free = BodyPose.pose(body, anim, new BodyPose.Rigging(r.limbs(), r.rig(), r.flex(), null, null), f, 1f);
                for (int i = 0; i < r.hands().size(); i++) {
                    BodyLimbs.Limb arm = r.hands().arms().get(i);
                    int end = arm.chain()[arm.chain().length - 1];
                    if (dist(frames[end].origin(), free[end].origin()) > 0.05) lifted++;
                    BodyAssembly.Placed p = body.bones().get(end);
                    Mat4 m = frames[end].scale(1, p.stretch(), 1);
                    for (BodyPart.Cube c : p.cubes()) {
                        for (int k = 0; k < 8; k++) {
                            double[] b = m.apply((k & 1) == 0 ? c.from()[0] : c.to()[0], (k & 2) == 0 ? c.from()[1] : c.to()[1],
                                    (k & 4) == 0 ? c.from()[2] : c.to()[2]);
                            double[] w = f.toWorld(b[0], b[1], b[2]);
                            double ground = trench.surface(w[0], w[2], w[1]);
                            assertTrue(w[1] >= ground - 1.5 / 16, "hand " + i + " sank " + (ground - w[1]) * 16 + "px into the ground at tick " + t + ": " + g.toJson());
                        }
                    }
                }
            }
        }
        assertTrue(found >= 10);
        assertTrue(lifted > 50, "hands did meet the ground: " + lifted);
    }

    @Test
    void aCentipedesStepsRunUpItsBodyInAWave() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int bodies = 0;
        for (long seed = 0; seed < 300 && bodies < 8; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            if (!body.family().equals("many") || g.gait().equals("stutter")) continue;
            bodies++;
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            LimbRig rig = new LimbRig(limbs, body.family());
            List<List<Integer>> starts = new ArrayList<>();
            for (int i = 0; i < limbs.size(); i++) starts.add(new ArrayList<>());
            boolean[] was = new boolean[limbs.size()];
            double z = 0;
            for (int t = 0; t < 160; t++) {
                z += 0.08;
                rig.tick(new BodyFrame(0, 0, z, 0, g.scale()), 0, 0.08, true, false, g.gait(), (x, zz, near) -> 0);
                int up = 0;
                for (int i = 0; i < limbs.size(); i++) {
                    if (rig.stepping(i)) up++;
                    if (rig.stepping(i) && !was[i] && t > 10) starts.get(i).add(t);
                    was[i] = rig.stepping(i);
                }
                assertTrue(up <= (limbs.size() + 1) / 2 + 1, "most feet stay down: " + up + "/" + limbs.size() + " " + g.toJson());
            }
            // From each step, the foot in front (same side) steps sooner than the one behind does.
            double forward = 0, backward = 0;
            int nf = 0, nb = 0;
            for (int i = 0; i < limbs.size(); i++) {
                assertTrue(starts.get(i).size() >= 3, "every foot keeps stepping " + g.toJson());
                for (int j = 0; j < limbs.size(); j++) {
                    BodyLimbs.Limb a = limbs.get(i), b = limbs.get(j);
                    if (a.side() != b.side() || b.segment() != a.segment() - 1) continue; // b is just in front of a
                    for (int ta : starts.get(i)) {
                        Integer next = starts.get(j).stream().filter(tb -> tb >= ta).findFirst().orElse(null);
                        if (next != null) {
                            forward += next - ta;
                            nf++;
                        }
                    }
                    for (int tb : starts.get(j)) {
                        Integer next = starts.get(i).stream().filter(ta -> ta > tb).findFirst().orElse(null);
                        if (next != null) {
                            backward += next - tb;
                            nb++;
                        }
                    }
                }
            }
            assertTrue(forward / nf < backward / nb, "the wave runs tail to head: " + forward / nf + " vs " + backward / nb + " " + g.toJson());
        }
        assertTrue(bodies >= 4);
    }

    @Test
    void aCentipedeOverAStepBendsToIt() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int bodies = 0;
        for (long seed = 0; seed < 300 && bodies < 6; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            if (!body.family().equals("many")) continue;
            bodies++;
            BodyPose.Rigging r = BodyPose.Rigging.build(body);
            assertTrue(r.rig().flexes(), "a centipede bends " + g.toJson());
            // Its front half (towards +Z) up on a block, its back half on the ground.
            LimbRig.Ground step = (x, z, near) -> z > 0 ? 1 : 0;
            BodyFrame f = new BodyFrame(0, 1, 0.3, 0, g.scale());
            for (int t = 0; t < 30; t++) r.rig().tick(f, 0, 0, true, false, g.gait(), step);
            double most = 0;
            for (int k = 1; k < r.flex().length; k++) most = Math.max(most, Math.abs(r.rig().bend(k, 1f)));
            assertTrue(most > 3, "the back bends down off the step: " + most + " " + g.toJson());
            Mat4[] frames = BodyPose.pose(body, null, r, f, 1f);
            int far = 0;
            for (int i = 0; i < r.limbs().size(); i++) {
                BodyLimbs.Limb l = r.limbs().get(i);
                double[] ankle = frames[l.chain()[l.chain().length - 1]].origin();
                double[] foot = r.rig().foot(i, 1f);
                double[] want = f.toBody(foot[0], foot[1], foot[2]);
                want[1] += l.drop();
                if (dist(ankle, want) > 0.6) far++;
            }
            assertEquals(0, far, "every foot on its foothold, above and below the step " + g.toJson());
        }
        assertTrue(bodies >= 3);
    }

    @Test
    void feetInTheAirNeverPassThroughTheGround() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        LimbRig.Ground stairs = (x, z, near) -> Math.max(0, Math.floor(z - 1) * 0.5);
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            if (limbs.isEmpty()) continue;
            LimbRig rig = new LimbRig(limbs, body.family());
            double z = 0;
            for (int t = 0; t < 70; t++) {
                z += 0.1;
                rig.tick(new BodyFrame(0, stairs.surface(0, z, 0), z, 0, g.scale()), 0, 0.1, true, false, g.gait(), stairs);
                for (int i = 0; i < limbs.size(); i++) {
                    for (float partial : new float[]{0.5f, 1f}) {
                        double[] foot = rig.foot(i, partial);
                        assertTrue(foot[1] >= stairs.surface(foot[0], foot[2], foot[1]) - 1e-9,
                                "foot " + i + " in the step at tick " + t + "+" + partial + " " + g.toJson());
                    }
                }
            }
        }
    }

    @Test
    void glidersNeverLiftTheirFeetAndLimpersScrapeTheBadLeg() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = new BodyGenome(5, "upright", "slender", 1, "blank", "gaunt", "gaunt", "human", "human", List.of(),
                "waxy", "glide", List.of("stare"), 1.0, 0xFFFFFF);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
        for (String gait : new String[]{"glide", "limp", "offbeat"}) {
            LimbRig rig = new LimbRig(limbs, body.family());
            double z = 0, highest = 0;
            for (int t = 0; t < 80; t++) {
                z += 0.1;
                rig.tick(new BodyFrame(0, 0, z, 0, 1), 0, 0.1, true, false, gait, (x, zz, near) -> 0);
                for (int i = 0; i < limbs.size(); i++) {
                    double y = rig.foot(i, 1f)[1];
                    boolean dragged = gait.equals("glide") || (gait.equals("limp") && limbs.get(i).side() < 0);
                    if (dragged) assertEquals(0, y, 1e-9, gait + ": foot " + i + " stays on the ground");
                    else highest = Math.max(highest, y);
                }
            }
            if (!gait.equals("glide")) assertTrue(highest > 0.05, gait + ": the other feet do lift");
        }
    }

    @Test
    void threeBoneArmsReachInAZigzagWithoutFlicker() {
        double[][] arm = {{0, 27, 0}, {0, 18, 0}, {0, 9, 0}, {0, 0, 0}};
        double[] pole = {0, 0, 1};
        double[] target = {2, 6, -5};
        double[][] out = LimbIK.solve(arm, target, pole);
        assertEquals(0, dist(out[3], target), 1e-6);
        for (int i = 0; i < 3; i++) assertEquals(9, dist(out[i], out[i + 1]), 1e-6);
        // The first joint swings out towards the pole, the second back the other way.
        double[] line = LimbIK.lerp(out[0], target, 0); // root
        double[] u = norm(sub(target, line));
        assertTrue(side(out[1], line, u, pole) > 0.5, "first joint towards the pole");
        assertTrue(side(out[2], out[1], norm(sub(target, out[1])), pole) < -0.5, "second joint away from it");
        // A small move of the target is a small move of every joint.
        double[][] near = LimbIK.solve(arm, new double[]{2.05, 6.05, -5.05}, pole);
        for (int i = 0; i < 4; i++) assertTrue(dist(out[i], near[i]) < 0.5, "joint " + i + " jumped " + dist(out[i], near[i]));
        // Out of reach: straight at it.
        double[][] far = LimbIK.solve(arm, new double[]{0, -20, 0}, pole);
        assertEquals(27, dist(far[0], far[3]), 1e-6);
    }

    private static double side(double[] p, double[] from, double[] u, double[] pole) {
        double[] v = sub(p, from);
        double along = v[0] * u[0] + v[1] * u[1] + v[2] * u[2];
        double[] perp = {v[0] - u[0] * along, v[1] - u[1] * along, v[2] - u[2] * along};
        return perp[0] * pole[0] + perp[1] * pole[1] + perp[2] * pole[2];
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
