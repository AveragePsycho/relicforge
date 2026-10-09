package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGait;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, step 4: how each class moves (a Strider's planted feet, its list and kneel). */
class BlightHegemonGaitTest {
    private static HegemonGenome strider(long seed) {
        return HegemonGen.generate(seed, 200, Aspect.HOLLOW, HegemonGenome.Locomotion.STRIDER);
    }

    @Test
    void bodyAndWorldFramesRoundTrip() {
        V3 o = new V3(10, 64, -3), v = new V3(1.5, 2, -4);
        for (double yaw : new double[]{0, 37, -120, 270}) {
            V3 back = HegemonGait.toBody(HegemonGait.toWorld(v, o, yaw), o, yaw);
            assertEquals(0, back.sub(v).length(), 1e-9);
        }
    }

    @Test
    void aWalkingStridersFeetStayPlantedAndWithinReach() {
        for (long seed = 1; seed <= 25; seed++) {
            HegemonGenome g = strider(seed * 17);
            boolean[] alive = HegemonBoxes.alive(g.parts(), null);
            V3 o = V3.ZERO;
            double yaw = 30;
            List<HegemonGait.Foot> feet = HegemonGait.plant(g, o, yaw, (x, z) -> 0.0);
            V3 v = new V3(HegemonGait.speed(g, alive), 0, 0);
            int steps = 0;
            for (long t = 0; t < 300; t++) {
                List<HegemonGait.Foot> was = feet;
                o = o.add(v);
                feet = HegemonGait.step(g, alive, feet, o, yaw, v, t, (x, z) -> 0.0);
                for (HegemonGait.Foot f : feet) {
                    if (f.start() == t) steps++;
                    HegemonGait.Foot before = was.stream().filter(w -> w.part() == f.part()).findFirst().orElseThrow();
                    if (!f.stepping(t) && !before.stepping(t - 1)) assertEquals(before.at(t - 1, 1), f.at(t, 1), "a planted foot doesn't slide");
                }
                var inBody = HegemonGait.inBody(feet, o, yaw, t, 1);
                List<HegemonPose.Posed> posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, t, new HegemonPose.Stance(inBody, V3.X, 0, Double.NaN, 1));
                for (int shin : HegemonGait.shins(g, null)) {
                    HegemonPart thigh = g.parts().get(g.parts().get(shin).parent());
                    double reach = thigh.size() + g.parts().get(shin).size();
                    double d = inBody.get(shin).sub(posed.get(g.parts().get(shin).parent()).at()).length();
                    assertTrue(d <= reach * 1.02, g.name() + " leg " + shin + " stretched to " + d + " of " + reach + " at " + t);
                    assertEquals(0, posed.get(shin).end().sub(inBody.get(shin)).length(), 1e-6, "the foot is where it's planted");
                }
            }
            assertTrue(steps > 10, "it walked (" + steps + " steps)");
        }
    }

    @Test
    void cutLegsMakeItListThenKneel() {
        HegemonGenome g = strider(99);
        List<Integer> shins = HegemonGait.shins(g, null);
        long[] bits = HegemonBoxes.all(g.parts().size());
        int cut = shins.get(0), thigh = g.parts().get(cut).parent();
        bits[thigh / 64] &= ~(1L << (thigh % 64));
        boolean[] alive = HegemonBoxes.alive(g.parts(), bits);
        assertFalse(alive[cut]);
        double[] list = HegemonGait.list(g, alive);
        assertNotEquals(0, list[2]);
        var posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, 0,
                new HegemonPose.Stance(java.util.Map.of(), new V3(list[0], 0, list[1]), list[2], Double.NaN, 0));
        var rest = HegemonPose.at(g, HegemonPose.Act.REST, 0, 0);
        assertTrue(posed.get(thigh).at().y() < rest.get(thigh).at().y(), "the side of the cut leg sinks");
        assertEquals(shins.size() <= 2, HegemonGait.kneels(g, alive));
        for (int s : shins.subList(0, (shins.size() + 1) / 2)) {
            int t = g.parts().get(s).parent();
            bits[t / 64] &= ~(1L << (t % 64));
        }
        assertTrue(HegemonGait.kneels(g, HegemonBoxes.alive(g.parts(), bits)));
        assertEquals(0, HegemonGait.speed(g, HegemonBoxes.alive(g.parts(), bits)));
    }

    @Test
    void aStanceWithNothingInItChangesNothing() {
        for (long seed = 1; seed <= 30; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 220);
            assertEquals(HegemonPose.at(g, HegemonPose.Act.REST, 0, 77), HegemonPose.at(g, HegemonPose.Act.REST, 0, 77, HegemonPose.Stance.NONE));
        }
    }

    /** The furthest any part moved between two poses. */
    private static double jump(List<HegemonPose.Posed> a, List<HegemonPose.Posed> b) {
        double m = 0;
        for (int i = 0; i < a.size(); i++) m = Math.max(m, Math.max(a.get(i).at().sub(b.get(i).at()).length(), a.get(i).end().sub(b.get(i).end()).length()));
        return m;
    }

    @Test
    void aCoilsSpineNeverJumpsWhenItsPaceChanges() {
        for (long seed = 1; seed <= 12; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 31, 200, Aspect.HOLLOW, HegemonGenome.Locomotion.COIL);
            // Late in a long-running world (a big clock), it starts, stops and starts again, its pace eased the way
            // the entity eases it.
            double pace = 0, wave = 0, worst = 0;
            List<HegemonPose.Posed> was = null;
            for (long t = 2_000_000; t < 2_000_400; t++) {
                double want = (t / 80) % 2 == 0 ? 1 : 0;
                pace += (want - pace) * 0.15;
                wave += 0.06 + 0.12 * pace;
                var posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, t, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, Double.NaN, pace, wave));
                if (was != null) worst = Math.max(worst, jump(was, posed));
                was = posed;
            }
            assertTrue(worst < 1.5, g.name() + " jumped " + worst + " in a tick");
        }
    }

    @Test
    void aRollerRocksUprightAsItOpensWithoutAJump() {
        for (long seed = 1; seed <= 12; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 37, 200, Aspect.HOLLOW, HegemonGenome.Locomotion.ROLLER);
            double roll = 2.3 + seed; // wherever it stopped
            var shut = HegemonPose.at(g, HegemonPose.Act.REST, 0, 100, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, roll, 0));
            var starting = HegemonPose.at(g, HegemonPose.Act.EXPOSE, 0, 100, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, roll, 0));
            assertEquals(0, jump(shut, starting), 1e-9, "opening starts from where it stands");
            var open = HegemonPose.at(g, HegemonPose.Act.EXPOSE, 1, 100, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, roll, 0));
            var upright = HegemonPose.at(g, HegemonPose.Act.EXPOSE, 1, 100, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, Math.rint(roll / (2 * Math.PI)) * 2 * Math.PI, 0));
            assertEquals(0, jump(open, upright), 1e-6, "open, it stands upright whatever its roll");
            List<HegemonPose.Posed> was = shut;
            for (int k = 1; k <= 30; k++) {
                double f = k / 30.0, e = f * f * (3 - 2 * f);
                var posed = HegemonPose.at(g, HegemonPose.Act.EXPOSE, e, 100, new HegemonPose.Stance(java.util.Map.of(), V3.X, 0, roll, 0));
                assertTrue(jump(was, posed) < Hegemon.span(200) * 0.2, g.name() + " jumped opening at " + k);
                was = posed;
            }
        }
    }
}
