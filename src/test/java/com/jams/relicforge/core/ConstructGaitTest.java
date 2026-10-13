package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.ConstructGait;
import com.jams.relicforge.core.blight.annex.ConstructPlan;
import com.jams.relicforge.core.blight.hegemon.HegemonGait;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf327: a walking Construct's feet stay planted and step, and its wheel rolls the way it goes. */
class ConstructGaitTest {
    static ConstructPlan.Plan find(Locomotion loco, int strain) {
        for (long seed = 1; seed < 2000; seed++) {
            ConstructPlan.Plan p = ConstructPlan.of(seed * 7919, strain);
            if (p.genome().locomotion() == loco) return p;
        }
        throw new AssertionError("no " + loco);
    }

    @Test
    void walkersPlantTheirFeetAndStepWithinReach() {
        for (int strain : new int[]{125, 200, 350}) {
            ConstructPlan.Plan plan = find(Locomotion.STRIDER, strain);
            ConstructGait gait = new ConstructGait(plan.genome(), plan.span());
            double heading = 0, x = 0, z = 0;
            int steps = 0;
            Map<Integer, V3> planted = new HashMap<>();
            for (long t = 0; t < 200; t++) {
                double v = t % 100 < 80 ? 0.13 : 0;
                heading += 0.01;
                x += -Math.sin(heading) * v;
                z += Math.cos(heading) * v;
                V3 at = new V3(x, 0, z);
                double yaw = Math.toDegrees(heading);
                gait.tick(at, yaw, t, (a, b) -> 0.0);
                List<HegemonPose.Posed> posed = HegemonPose.at(plan.genome(), HegemonPose.Act.REST, 0, t, gait.stance(at, yaw, t, 1));
                for (ConstructGait.Foot f : gait.feet()) {
                    if (f.start() == t) steps++;
                    V3 w = HegemonGait.toWorld(posed.get(f.part()).end(), at, yaw), want = f.at(t, 0);
                    assertTrue(Math.hypot(w.x() - want.x(), w.z() - want.z()) < 0.05, "the leg reaches its foot (strain " + strain + ", tick " + t + ")");
                    if (!f.stepping(t) && t > 0) {
                        V3 was = planted.get(f.part());
                        if (was != null && f.start() < t - f.ticks()) assertEquals(was, f.to(), "a planted foot doesn't slide");
                    }
                    planted.put(f.part(), f.to());
                }
            }
            assertTrue(steps > gait.feet().size() * 4, "it steps as it walks: " + steps);
        }
    }

    @Test
    void wheelsRollAlongTheWayTheyGo() {
        ConstructPlan.Plan plan = find(Locomotion.ROLLER, 200);
        ConstructGait gait = new ConstructGait(plan.genome(), plan.span());
        double yaw = 30, a = Math.toRadians(yaw);
        double slip = 0;
        int n = 0;
        V3 low = null;
        int lowPart = -1;
        for (long t = 0; t < 120; t++) {
            V3 at = new V3(-Math.sin(a) * 0.13 * t, 0, Math.cos(a) * 0.13 * t);
            gait.tick(at, yaw, t, (p, q) -> 0.0);
            double body = ConstructGait.bodyYaw(plan.genome(), yaw);
            List<HegemonPose.Posed> posed = HegemonPose.at(plan.genome(), HegemonPose.Act.REST, 0, t, gait.stance(at, yaw, t, 1));
            if (low != null && t > 3) {
                V3 w = HegemonGait.toWorld(posed.get(lowPart).at(), at, body);
                slip += Math.hypot(w.x() - low.x(), w.z() - low.z());
                n++;
            }
            low = null;
            for (HegemonPose.Posed p : posed) {
                if (!p.part().has(HegemonPart.RIM)) continue;
                V3 w = HegemonGait.toWorld(p.at(), at, body);
                if (low == null || w.y() < low.y()) {
                    low = w;
                    lowPart = p.index();
                }
            }
        }
        // Rolling, the rim at the ground barely moves; sliding (or rolling sideways) it moves as fast as the body or faster.
        assertTrue(slip / n < 0.13 * 0.4, "the rim at the ground moves " + slip / n + " a tick");
    }
}
