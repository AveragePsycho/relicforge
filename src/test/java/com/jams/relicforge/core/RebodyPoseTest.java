package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf549: a body that changes between ticks (a new one synced, a mutation) is drawn once with the
 * rigging built for the old one before the next tick rebuilds it. With fewer bones than the old,
 * its hands named bones past the end (ArrayIndexOutOfBounds in BodyPose.joints, a client crash).
 */
class RebodyPoseTest {

    @Test
    void poseWithARiggingFromABiggerBodyNeverIndexesPastTheEnd() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        List<BodyAssembly.Assembled> bodies = new ArrayList<>();
        List<BodyGenome> genomes = new ArrayList<>();
        for (long seed = 0; seed < 120; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            genomes.add(g);
            bodies.add(BodyAssembly.assemble(pool, g));
        }
        int tried = 0;
        for (int a = 0; a < bodies.size() && tried < 30; a++) {
            BodyAssembly.Assembled old = bodies.get(a);
            BodyPose.Rigging r = BodyPose.Rigging.build(old);
            if (r.hands() == null && r.rig() == null) continue;
            // On its feet, so the walking limbs reach for their footholds too, not only the hands.
            BodyGenome was = genomes.get(a);
            if (r.rig() != null) {
                for (int t = 0; t < 10; t++) {
                    r.rig().tick(new BodyFrame(0, 0, t * 0.1, 0, was.scale()), 0, 0.1, true, false, was.gait(), (x, z, near) -> 0);
                }
            }
            int most = most(r);
            for (int b = 0; b < bodies.size() && tried < 30; b++) {
                BodyAssembly.Assembled now = bodies.get(b);
                if (most < now.bones().size()) continue;
                tried++;
                assertFalse(r.fits(now), "a rigging naming bone " + most + " fits a body of " + now.bones().size());
                BodyGenome g = genomes.get(b);
                BodyFrame f = new BodyFrame(0, 0, 0, 0, g.scale());
                double[][] anim = BodyAnimator.pose(now, new BodyAnimator.Input(3f, 1f, 10, 0, 0, false, false,
                        false, false, 0.5f, b, g.gait(), false));
                Mat4[] frames = BodyPose.pose(now, anim, r, f, 1f, new double[3], 0, 10);
                assertEquals(now.bones().size(), frames.length);
            }
        }
        assertTrue(tried > 0, "no body with fewer bones than another's rigging names");
    }

    @Test
    void aRiggingFitsTheBodyItWasBuiltFor() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 40; seed++) {
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            assertTrue(BodyPose.Rigging.build(body).fits(body), "seed " + seed);
        }
    }

    /** The highest bone any of its limbs or arms name. */
    private static int most(BodyPose.Rigging r) {
        int most = -1;
        List<List<BodyLimbs.Limb>> all = new ArrayList<>(List.of(r.limbs()));
        if (r.hands() != null) all.add(r.hands().arms());
        for (List<BodyLimbs.Limb> of : all) {
            for (BodyLimbs.Limb l : of) for (int i : l.chain()) most = Math.max(most, i);
        }
        return most;
    }
}
