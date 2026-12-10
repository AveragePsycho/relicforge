package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyFit;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.LimbIK;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LimbIKTest {
    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Test
    void twoBoneReachesKeepsLengthsAndBendsTowardsThePole() {
        double[][] leg = {{0, 24, 0}, {0, 12, 0}, {0, 0, 0}};
        double[] target = {0, 4, -6};
        double[][] out = LimbIK.solve(leg, target, new double[]{0, 0, -1});
        assertEquals(0, dist(out[2], target), 1e-6);
        assertEquals(12, dist(out[0], out[1]), 1e-6);
        assertEquals(12, dist(out[1], out[2]), 1e-6);
        assertTrue(out[1][2] < -3, "the knee comes forward: " + out[1][2]);
        double[][] back = LimbIK.solve(leg, target, new double[]{0, 0, 1});
        assertTrue(back[1][2] > out[1][2], "a backward pole bends the other way");
    }

    @Test
    void outOfReachStretchesStraightTowardsTheTarget() {
        double[][] leg = {{0, 24, 0}, {0, 12, 0}, {0, 0, 0}};
        double[][] out = LimbIK.solve(leg, new double[]{0, -20, 0}, new double[]{0, 0, -1});
        assertEquals(12, dist(out[0], out[1]), 1e-3);
        assertEquals(24, dist(out[0], out[2]), 1e-3);
        assertTrue(out[2][1] < out[1][1]);
    }

    @Test
    void frameConversionRoundTripsAndFacesTheRightWay() {
        BodyFrame f = new BodyFrame(10, 64, -5, 37, 1.1);
        double[] w = f.toWorld(3, 5, -7);
        double[] b = f.toBody(w[0], w[1], w[2]);
        assertEquals(3, b[0], 1e-9);
        assertEquals(5, b[1], 1e-9);
        assertEquals(-7, b[2], 1e-9);
        // Body -Z is the way Minecraft says a body with this yaw faces: (-sin yaw, 0, cos yaw).
        BodyFrame g = new BodyFrame(0, 0, 0, 37, 1);
        double[] ahead = g.toWorld(0, 0, -16);
        assertEquals(-Math.sin(Math.toRadians(37)), ahead[0], 1e-9);
        assertEquals(Math.cos(Math.toRadians(37)), ahead[2], 1e-9);
    }

    @Test
    void walkingFeetStayPlantedTakeTurnsAndTheSolvedFootLandsOnTheFoothold() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        LimbRig.Ground flat = (x, z, near) -> 0;
        int walkers = 0;
        for (long seed = 0; seed < 120; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            if (limbs.isEmpty()) continue;
            walkers++;
            if (body.family().equals("biped")) assertTrue(limbs.stream().allMatch(l -> l.kind() == BodyAssembly.Kind.LEG));
            LimbRig rig = new LimbRig(limbs, body.family());
            double z = 0;
            double[][] last = new double[limbs.size()][];
            boolean[] wasStepping = new boolean[limbs.size()];
            int[] steps = new int[limbs.size()];
            for (int tick = 0; tick < 80; tick++) {
                z += 0.1;
                BodyFrame f = new BodyFrame(0, 0, z, 0, g.scale());
                rig.tick(f, 0, 0.1, true, false, "offbeat", flat);
                for (int i = 0; i < limbs.size(); i++) {
                    double[] foot = rig.foot(i, 1f);
                    if (!rig.stepping(i) && !wasStepping[i] && last[i] != null) {
                        assertEquals(0, dist(foot, last[i]), 1e-9, "a planted foot doesn't slide: " + g.toJson());
                    }
                    if (rig.stepping(i) && !wasStepping[i]) steps[i]++;
                    if (!rig.stepping(i)) assertEquals(0, foot[1], 1e-9, "planted on the ground");
                    last[i] = foot;
                    wasStepping[i] = rig.stepping(i);
                }
                if (tick % 10 == 9) {
                    double[][] anim = BodyAnimator.pose(body, new BodyAnimator.Input(tick * 0.5f, 1f, tick, 0, 0, false, false,
                            false, false, 0, seed, g.gait(), false));
                    Mat4[] frames = BodyPose.pose(body, anim, limbs, rig, f, 1f);
                    for (int i = 0; i < limbs.size(); i++) {
                        BodyLimbs.Limb l = limbs.get(i);
                        double[] ankle = frames[l.chain()[l.chain().length - 1]].origin();
                        double[] hip = frames[l.chain()[0]].origin();
                        double[] foot = rig.foot(i, 1f);
                        double[] want = f.toBody(foot[0], foot[1], foot[2]);
                        want[1] += l.drop();
                        for (double[] fr : new double[][]{ankle}) for (double v : fr) assertTrue(Double.isFinite(v));
                        if (dist(hip, want) < l.length() * 0.98) {
                            assertEquals(0, dist(ankle, want), 0.2, "the foot reaches its foothold: " + g.toJson());
                        }
                    }
                }
            }
            for (int i = 0; i < limbs.size(); i++) assertTrue(steps[i] >= 2, "every walking limb steps: " + g.toJson());
        }
        assertTrue(walkers > 60);
    }

    /** Gore: a body that has lost a leg sags toward it and stands lower, and the lost leg never steps. */
    @Test
    void aLostLegLeavesTheBodySaggingTowardIt() throws java.io.IOException {
        BodyPool pool = FacsimileTest.pool();
        int checked = 0;
        for (long seed = 0; seed < 300 && checked < 5; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            if (!body.family().equals("biped")) continue;
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            if (limbs.size() != 2) continue;
            LimbRig.Ground flat = (x, z, nearY) -> 0;
            LimbRig whole = new LimbRig(limbs, body.family()), hurt = new LimbRig(limbs, body.family());
            int lost = limbs.get(0).side() > 0 ? 0 : 1;
            hurt.wound(lost, true, false);
            boolean stepped = false;
            for (int tick = 0; tick < 60; tick++) {
                BodyFrame f = new BodyFrame(0, 0, tick * 0.08, 0, g.scale());
                whole.tick(f, 0, 0.08, true, false, g.gait(), flat);
                hurt.tick(f, 0, 0.08, true, false, g.gait(), flat);
                stepped |= hurt.stepping(lost);
            }
            BodyFrame f = new BodyFrame(0, 0, 60 * 0.08, 0, g.scale());
            BodyFit.Fit a = whole.fit(1f, f), b = hurt.fit(1f, f);
            assertFalse(stepped, "a lost leg never steps " + g.toJson());
            assertTrue(b.dy() < a.dy() - 0.1, "stands lower " + a.dy() + " vs " + b.dy());
            assertTrue(Math.abs(b.roll()) > Math.abs(a.roll()) + 0.5, "leans toward the gap " + a.roll() + " vs " + b.roll());
            checked++;
        }
        assertTrue(checked > 0);
    }

    /** Runs a body over ground for a while and returns the solved pose of its last frame (checks every frame). */
    private static void walk(BodyPool pool, BodyGenome g, LimbRig.Ground ground, double speed, int ticks, String why) {
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
        LimbRig rig = new LimbRig(limbs, body.family());
        double z = 0;
        int checks = 0, hung = 0;
        for (int tick = 0; tick < ticks; tick++) {
            z += speed;
            BodyFrame f = new BodyFrame(0, ground.surface(0, z, 0), z, 0, g.scale());
            rig.tick(f, 0, speed, true, false, g.gait(), ground);
            if (tick < 4) continue; // let the body settle onto its feet
            Mat4[] frames = BodyPose.pose(body, null, limbs, rig, f, 1f);
            for (int i = 0; i < limbs.size(); i++) {
                if (rig.stepping(i)) continue;
                BodyLimbs.Limb l = limbs.get(i);
                double[] ankle = frames[l.chain()[l.chain().length - 1]].origin();
                double[] foot = rig.foot(i, 1f);
                double[] want = f.toBody(foot[0], foot[1], foot[2]);
                want[1] += l.drop();
                double[] hip = frames[l.chain()[0]].origin();
                double flat = Math.hypot(hip[0] - want[0], hip[2] - want[2]);
                checks++;
                if (dist(ankle, want) > 1) hung++;
                if (flat < l.length() * 0.9) {
                    assertEquals(0, dist(ankle, want), 0.6, why + ": planted foot " + i + " left hanging at tick " + tick + " " + g.toJson());
                }
            }
        }
        // Even a foot dragged out of reach (the body outran it) is only briefly off its foothold.
        assertTrue(hung <= Math.max(2, checks * 0.04), why + ": feet off their footholds " + hung + "/" + checks + " " + g.toJson());
    }

    @Test
    void mismatchedLegsSinkAndLeanSoBothFeetTouch() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (String[] legs : new String[][]{{"stilts", "stumps"}, {"stumps", "stilts"}, {"stilts", "human"}, {"backward_knee", "stumps"}}) {
            BodyGenome g = new BodyGenome(5, "upright", "slender", 1, "blank", "gaunt", "gaunt", legs[0], legs[1], List.of(),
                    "waxy", "offbeat", List.of("stare"), 1.0, 0xFFFFFF);
            walk(pool, g, (x, z, near) -> 0, 0.1, 60, legs[0] + "/" + legs[1]);
            // Standing still too.
            walk(pool, g, (x, z, near) -> 0, 0, 30, legs[0] + "/" + legs[1] + " standing");
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
            LimbRig rig = new LimbRig(limbs, body.family());
            BodyFrame f = new BodyFrame(0, 0, 0, 0, 1);
            for (int t = 0; t < 20; t++) rig.tick(f, 0, 0, true, false, "offbeat", (x, z, near) -> 0);
            var fit = rig.fit(1f, f);
            assertTrue(fit.dy() < -2, "the body sinks to its short leg: " + fit);
            BodyLimbs.Limb shortLeg = limbs.stream().min(java.util.Comparator.comparingDouble(BodyLimbs.Limb::length)).orElseThrow();
            assertTrue(Math.signum(fit.roll()) == -Math.signum(shortLeg.hip()[0]) || Math.abs(fit.roll()) < 1e-6,
                    "it leans towards the short side: " + fit);
        }
    }

    @Test
    void randomBodiesNeverHangOverFlatGroundStairsOrSlopes() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        LimbRig.Ground flat = (x, z, near) -> 0;
        LimbRig.Ground stairs = (x, z, near) -> Math.max(0, Math.floor(z - 1) * 0.5);
        LimbRig.Ground slope = (x, z, near) -> Math.max(0, z * 0.35);
        for (long seed = 0; seed < 80; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            walk(pool, g, flat, 0.12, 50, "flat");
            walk(pool, g, stairs, 0.1, 60, "stairs");
            walk(pool, g, slope, 0.1, 60, "slope");
        }
    }

    @Test
    void handsOnAStepPitchACrawlerUp() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = new BodyGenome(9, "crawler", "slender", 1, "blank", "gaunt", "gaunt", "human", "human", List.of(),
                "waxy", "offbeat", List.of("stare"), 1.0, 0xFFFFFF);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
        LimbRig rig = new LimbRig(limbs, body.family());
        // The ground rises a block ahead of the body (towards +Z, which it faces at yaw 0).
        LimbRig.Ground ledge = (x, z, near) -> z > 0.3 ? 1 : 0;
        BodyFrame f = new BodyFrame(0, 0, 0, 0, 1);
        for (int t = 0; t < 20; t++) rig.tick(f, 0, 0, true, false, "offbeat", ledge);
        var fit = rig.fit(1f, f);
        assertTrue(fit.pitch() > 3, "nose up onto the ledge: " + fit);
    }

    @Test
    void frozenBodiesDontStepAndAirborneOnesLetGo() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = BodyGenerator.generate(pool, 21);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        List<BodyLimbs.Limb> limbs = BodyLimbs.walking(body);
        LimbRig rig = new LimbRig(limbs, body.family());
        LimbRig.Ground flat = (x, z, near) -> 0;
        rig.tick(new BodyFrame(0, 0, 0, 0, 1), 0, 0, true, false, "stutter", flat);
        double[] before = rig.foot(0, 1f);
        for (int t = 1; t < 20; t++) rig.tick(new BodyFrame(0, 0, t * 0.04, 0, 1), 0, 0.04, true, true, "stutter", flat);
        assertEquals(0, dist(before, rig.foot(0, 1f)), 1e-9, "held still, it doesn't step");
        for (int t = 0; t < 6; t++) rig.tick(new BodyFrame(0, 3, 4, 0, 1), 0, 0, false, false, "stutter", flat);
        assertEquals(0, rig.weight(1f), 1e-9);
    }
}
