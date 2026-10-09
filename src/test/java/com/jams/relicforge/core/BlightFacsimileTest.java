package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.FacsimileBlight;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight's way with a Facsimile: faces sealed, growths taken, necks and arms apart, comb on the right bone. */
class BlightFacsimileTest {

    @Test
    void readsEveryRolledBodyAndSealsItsFacesWhenDeep() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int sealed = 0, split = 0, taken = 0;
        for (long seed = 0; seed < 60; seed++) {
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            Anatomy a = FacsimileBlight.anatomy(body);
            assertTrue(a.body >= 1, "the first torso is the body (seed " + seed + ")");
            assertEquals(body.bones().size() + 1, a.parts.size());
            FacsimileBlight deep = FacsimileBlight.plan(body, seed, Strain.DEEP, List.of(Mutation.CROWN));
            FacsimileBlight light = FacsimileBlight.plan(body, seed, Strain.BLIGHTED, List.of(Mutation.CROWN));
            assertTrue(light.plates.size() <= deep.plates.size(), "fewer plates when only blighted");
            assertTrue(light.splits.isEmpty(), "nothing comes apart until deep");
            sealed += deep.plates.size();
            split += deep.splits.size();
            for (boolean h : deep.hidden) if (h) taken++;
            assertFalse(deep.growths.pieces.isEmpty(), "comb on every blighted Facsimile");
        }
        assertTrue(sealed > 60, "faces get sealed: " + sealed);
        assertTrue(split > 0 && taken > 0, "necks and arms split, growths taken: " + split + ", " + taken);
    }

    @Test
    void splitsMoveTheWholeSubtreeAndLeaveAThread() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 60; seed++) {
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            FacsimileBlight plan = FacsimileBlight.plan(body, seed, Strain.DEEP, List.of());
            if (plan.splits.isEmpty()) continue;
            Mat4[] rest = BodyPose.fk(body, null).world();
            Mat4[] frames = rest.clone();
            List<double[]> threads = new ArrayList<>();
            plan.apply(body, frames, 0, threads);
            assertFalse(threads.isEmpty());
            int s = plan.splits.get(0).bone();
            double[] a = rest[s].origin(), b = frames[s].origin();
            assertTrue(Math.hypot(Math.hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]) > 0.5, "the split bone moved");
            for (int i = 0; i < frames.length; i++) {
                if (body.bones().get(i).parent() != s) continue;
                double[] ra = rest[i].origin(), fb = frames[i].origin();
                assertEquals(fb[0] - ra[0], b[0] - a[0], 1e-6, "its children move with it");
            }
            return;
        }
        fail("no body split");
    }

    @Test
    void theBlightTakesTheBodyApartAndNeverShowsAFace() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        java.util.Set<String> features = java.util.Set.of("eye", "eye_shut", "eye_fish", "teeth", "fang", "mouth_teeth", "mouth_vertical",
                "face_human", "face_grin", "eyes_only", "face_half_r", "face_half_l", "mask", "palm", "player_head", "player_hat");
        for (long seed = 0; seed < 30; seed++) {
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            int last = 0;
            for (int stage : new int[]{Strain.BLIGHTED, Strain.DEEP, Strain.HOLLOWED}) {
                FacsimileBlight plan = FacsimileBlight.plan(body, seed, stage, List.of());
                Mat4[] frames = BodyPose.fk(body, null).world();
                plan.apply(body, frames, 10, new ArrayList<>());
                List<FacsimileBlight.Extra> extras = plan.warp(body, frames, 10);
                assertFalse(extras.isEmpty(), "shards from blighted on (seed " + seed + ")");
                assertTrue(extras.size() >= last, "deeper takes it further apart: " + extras.size() + " < " + last);
                last = extras.size();
                for (FacsimileBlight.Extra x : extras) {
                    assertFalse(features.contains(x.cube().mat()), "no feature on a shard or copy");
                    if (x.cube().faces() != null) for (String m : x.cube().faces().values()) assertFalse(features.contains(m));
                    for (int r = 0; r < 3; r++) for (int c = 0; c < 4; c++) assertTrue(Double.isFinite(x.frame().get(r, c)));
                }
            }
        }
    }
}
