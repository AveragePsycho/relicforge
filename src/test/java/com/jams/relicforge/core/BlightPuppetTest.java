package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.Mangle;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Puppet;
import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.LimbRig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight's puppet feet: detached legs planted by the Facsimile's rig, stepping on the Hive's counts. */
class BlightPuppetTest {

    static final LimbRig.Ground FLAT = (x, z, nearY) -> 0;

    private static Mangle deepCow(long seed) {
        return Mangle.plan(BlightMangleTest.cow(), seed, Strain.DEEP, List.of(Mutation.REACH));
    }

    @Test
    void detachedCowLegsBecomeFeetOnTheGround() {
        Anatomy a = BlightMangleTest.cow();
        Mangle m = deepCow(7);
        List<Puppet.Foot> feet = Puppet.feet(a, m);
        assertEquals(m.detached.size(), feet.size(), "every detached cow leg reaches the ground");
        for (Puppet.Foot f : feet) {
            BodyLimbs.Limb l = f.limb();
            assertEquals(0, l.home()[1], 1e-9, "home on the ground");
            assertEquals(l.hip()[1], l.length(), 1e-6, "standing straight: hip to sole is the whole leg");
            assertEquals(l.hip()[0], l.home()[0], 1e-6, "foot under the hip");
        }
    }

    @Test
    void raisedArmsAreNotFeet() {
        Anatomy a = BlightMangleTest.zombie();
        Mangle m = Mangle.plan(a, 3, Strain.DEEP, List.of(Mutation.REACH));
        for (Puppet.Foot f : Puppet.feet(a, m)) {
            int part = m.detached.get(f.detach()).part();
            assertTrue(part >= 5, "only legs (5, 6) stand: " + part);
        }
    }

    @Test
    void countsAreSharedAndAlternate() {
        List<Integer> seen = new ArrayList<>();
        for (long t = 0; t < 40; t++) {
            int c = Rot.count(t, 123, 40, 10);
            if (c >= 0) seen.add(c);
            assertEquals(c, Rot.count(t, 123, 40, 10));
        }
        assertEquals(10, seen.size(), "ten counts to a beat");
        for (int i = 1; i < seen.size(); i++) assertNotEquals(seen.get(i - 1), seen.get(i), "groups take turns");
    }

    @Test
    void hiveGaitStepsOnlyOnCounts() {
        Anatomy a = BlightMangleTest.cow();
        List<BodyLimbs.Limb> limbs = new ArrayList<>();
        for (Puppet.Foot f : Puppet.feet(a, deepCow(7))) limbs.add(f.limb());
        LimbRig rig = new LimbRig(limbs, "quadruped", false);
        double x = 0;
        for (long t = 0; t < 120; t++) {
            int count = Rot.count(t, 5, 40, 10);
            rig.beat(count);
            boolean[] was = new boolean[limbs.size()];
            for (int i = 0; i < was.length; i++) was[i] = rig.stepping(i);
            x += 0.08;
            rig.tick(new BodyFrame(x, 0, 0, 0, 1), 0.08, 0, true, false, "hive", FLAT);
            for (int i = 0; i < was.length; i++) {
                if (rig.stepping(i) && !was[i]) assertTrue(count >= 0, "a step starts only on a count (tick " + t + ")");
            }
        }
        for (int i = 0; i < limbs.size(); i++) {
            double[] foot = rig.foot(i, 1);
            assertTrue(Math.abs(foot[0] - x) < 1.5, "the feet keep up with the body: " + foot[0] + " vs " + x);
        }
    }

    @Test
    void hollowedPastDeep() {
        assertEquals(Strain.DEEP, Strain.stage(Strain.HOLLOWED_FROM - 1));
        assertEquals(Strain.HOLLOWED, Strain.stage(Strain.HOLLOWED_FROM));
        assertEquals(Strain.HOLLOWED, Strain.stage(400));
    }

    @Test
    void aHollowedCowIsADiagramOnStilts() {
        Anatomy a = BlightMangleTest.cow();
        for (long seed = 0; seed < 20; seed++) {
            Mangle m = Mangle.plan(a, seed, Strain.HOLLOWED, List.of(Mutation.CROWN));
            assertTrue(m.distorts());
            assertTrue(m.grow > 1, "it swells");
            assertTrue(m.detached.isEmpty() && m.lifts.isEmpty(), "it comes apart its own way when hollowed");
            assertEquals(5, m.exploded.size(), "four legs and the head float out");
            assertEquals(1, m.hollows.size());
            assertEquals(1, m.rings.size());
            assertTrue(List.of(3, 4, 6, 8).contains(m.stilts.size()), "symmetrical stilts: " + m.stilts.size());
            assertTrue(m.raise > 0);
            List<Puppet.Foot> feet = Puppet.feet(a, m);
            assertEquals(m.stilts.size(), feet.size(), "every stilt is a foot");
            for (Puppet.Foot f : feet) {
                BodyLimbs.Limb l = f.limb();
                double dx = l.home()[0] - l.hip()[0], dy = l.home()[1] - l.hip()[1], dz = l.home()[2] - l.hip()[2];
                double reach = Math.sqrt(dx * dx + dy * dy + dz * dz);
                assertTrue(reach < l.length(), "the knees bend at rest: " + reach + " < " + l.length());
                assertTrue(l.hip()[1] > Puppet.feet(a, deepCow(7)).get(0).limb().hip()[1], "held up higher than its own legs held it: " + l.hip()[1]);
            }
            // Symmetry: the hips' mean sits under the body's middle.
            double sx = 0;
            for (Mangle.Stilt st : m.stilts) sx += st.home()[0];
            assertEquals(0, sx / m.stilts.size(), 0.5, "balanced left and right");
        }
    }

    @Test
    void stiltsBendToTheirFootholds() {
        Mangle m = Mangle.plan(BlightMangleTest.cow(), 4, Strain.HOLLOWED, List.of());
        for (Puppet.Foot f : Puppet.feet(BlightMangleTest.cow(), m)) {
            Mangle.Stilt st = m.stilts.get(f.stilt());
            double[] hip = Puppet.toModel(BlightMangleTest.cow(), f.limb().hip());
            double[][] rest = new double[st.lengths().length + 1][];
            for (int j = 0; j < rest.length; j++) {
                double t = j / (double) (rest.length - 1);
                rest[j] = new double[]{hip[0] + (st.home()[0] - hip[0]) * t + st.out()[0] * 3 * Math.sin(Math.PI * t),
                        hip[1] + (st.home()[1] - hip[1]) * t + st.out()[1] * 3 * Math.sin(Math.PI * t),
                        hip[2] + (st.home()[2] - hip[2]) * t + st.out()[2] * 3 * Math.sin(Math.PI * t)};
            }
            double[] target = {st.home()[0] + 2, st.home()[1], st.home()[2] - 1};
            double[][] c = com.jams.relicforge.core.facsimile.LimbIK.solve(rest, target, st.out());
            double[] end = c[c.length - 1];
            assertEquals(0, Math.hypot(Math.hypot(end[0] - target[0], end[1] - target[1]), end[2] - target[2]), 0.25, "the foot lands (FABRIK for long chains: within a quarter pixel)");
            double[] knee = c[1];
            double mid = hip[1] + (target[1] - hip[1]) * 0.5;
            assertTrue(knee[1] < mid, "the first knee stands up off the line to the foot (model up is -Y): " + knee[1] + " vs " + mid);
        }
    }
}
