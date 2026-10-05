package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** Ducking under a low roof (BodyPose.duck): a neck bends for it, the body doesn't fold. */
class NeckDuckTest {

    @Test
    void aNeckBendsAndItsTrunkStaysPutWhileItsHeadKeepsLookingAhead() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int necks = 0;
        for (long seed = 0; seed < 400; seed++) {
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            if (BodyPose.neckLength(a) < 2) continue;
            necks++;
            BodyFrame fr = new BodyFrame(0, 0, 0, 0, a.scale());
            Mat4[] rest = BodyPose.pose(a, null, null, fr, 1f, null, 0, 0);
            Mat4[] down = BodyPose.pose(a, null, null, fr, 1f, null, 0, 40);
            double top = 0, ducked = 0;
            for (int i = 0; i < a.bones().size(); i++) {
                BodyAssembly.Placed p = a.bones().get(i);
                if (p.kind() == BodyAssembly.Kind.TORSO) {
                    assertArrayEquals(rest[i].origin(), down[i].origin(), 1e-9, seed + ": its trunk doesn't bow");
                }
                if (p.kind() == BodyAssembly.Kind.HEAD && !p.role().equals("neck")) {
                    top = Math.max(top, rest[i].origin()[1]);
                    ducked = Math.max(ducked, down[i].origin()[1]);
                    // Its face stays roughly ahead: the head's forward (-Z) turned no more than 30 degrees down.
                    double[] r = down[i].rotation(), r0 = rest[i].rotation();
                    double was = Math.toDegrees(Math.asin(-r0[5])), now = Math.toDegrees(Math.asin(-r[5]));
                    assertTrue(Math.abs(now - was) < 30, seed + ": head pitch " + was + " -> " + now);
                }
            }
            assertTrue(ducked < top - 1, seed + ": its head comes down (" + top + " -> " + ducked + " px)");
        }
        assertTrue(necks > 3, "long necks: " + necks);
    }

    @Test
    void aCentipedeDucksItsHeadWithoutTippingTheBodyItWalksOn() throws IOException {
        // Its legs are arms: the trunk they hang from must not bow, or the whole body tips over, stiff,
        // after its feet were placed (it went rigid crawling through gaps).
        BodyPool pool = FacsimileTest.pool();
        int centipedes = 0;
        for (long seed = 0; seed < 400; seed++) {
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            if (!a.family().equals("many")) continue;
            centipedes++;
            BodyFrame fr = new BodyFrame(0, 0, 0, 0, a.scale());
            Mat4[] rest = BodyPose.pose(a, null, null, fr, 1f, null, 0, 0);
            Mat4[] down = BodyPose.pose(a, null, null, fr, 1f, null, 0, 75);
            for (com.jams.relicforge.core.facsimile.BodyLimbs.Limb l : com.jams.relicforge.core.facsimile.BodyLimbs.walking(a)) {
                for (int b : l.chain()) assertArrayEquals(rest[b].origin(), down[b].origin(), 1e-9, seed + ": leg bone " + b + " stays put");
            }
        }
        assertTrue(centipedes > 3, "centipedes: " + centipedes);
    }
}
