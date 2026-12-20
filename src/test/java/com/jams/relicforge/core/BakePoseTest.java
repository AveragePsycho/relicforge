package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipLibrary;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W1: baked clips pose a body exactly as BodyAnimator + BodyPose.fk did, with no allocation. */
class BakePoseTest {

    @Test
    void sampledClipsMatchTheAnimator() throws IOException {
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            ClipSet clips = ClipLibrary.of(r.body(), b);
            assertSame(b.clips, clips);
            float[] out = new float[b.parts * 12];
            // (LUNGE is authored since animation A2: HuntClips, a whole-body launch.)
            for (int clip : new int[]{ClipSet.WALK, ClipSet.SPRINT, ClipSet.CRAWL, ClipSet.LIMP, ClipSet.GRAB}) {
                for (int f = 0; f < clips.frames; f++) {
                    double t = ClipLibrary.time(clip, f);
                    Pose.compute(b, clips, clip, (float) t, out);
                    Mat4[] want = BodyPose.fk(r.body(), BodyAnimator.pose(r.body(), ClipLibrary.input(r.body(), clip, t)),
                            ClipLibrary.rootFrame(clips, clip, f)).world();
                    for (int p = 0; p < b.parts; p++) {
                        Mat4 m = want[b.bone[p]];
                        for (int row = 0; row < 3; row++)
                            for (int c = 0; c < 4; c++)
                                assertEquals(m.get(row, c), out[p * 12 + row * 4 + c], 1e-3,
                                        r.kind().key() + " " + ClipSet.NAMES[clip] + " frame " + f + " part " + p);
                    }
                }
            }
        }
    }

    @Test
    void loopsWrapAndBlendsStayBetween() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[0], 7);
        BakedBody b = r.baked();
        float[] a = new float[b.parts * 12], c = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.WALK, 0f, a);
        Pose.compute(b, b.clips, ClipSet.WALK, 1f, c);
        assertArrayEquals(a, c, 1e-5f, "a loop's phase 1 is its phase 0");
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, ClipSet.SPRINT, 0.3f, 0, -1, 0, 0, 0, 0, a);
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, a.length > 0 ? ClipSet.WALK : 0, 0.3f, 0, -1, 0, 0, 0, 0, c);
        assertArrayEquals(a, c, 0f, "blend 0 is all of clip a");
        // An additive one-shot at weight 0 changes nothing; at weight 1 its frame 0 (lunge not yet swung) still reaches.
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, ClipSet.WALK, 0.3f, 0, ClipSet.LUNGE, 0.5f, 0, 0, 0, c);
        assertArrayEquals(a, c, 0f);
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, ClipSet.WALK, 0.3f, 0, ClipSet.LUNGE, 0.5f, 1, 0, 0, c);
        assertFalse(java.util.Arrays.equals(a, c));
        // Head look turns only the head and is clamped.
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0.2f, ClipSet.IDLE_STAND, 0.2f, 0, -1, 0, 0, 60, 0, a);
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0.2f, ClipSet.IDLE_STAND, 0.2f, 0, -1, 0, 0, 170, 0, c);
        assertArrayEquals(a, c, 0f, "look clamped at 60");
        for (int clip = 0; clip < ClipSet.COUNT; clip++) {
            for (float ph = 0; ph <= 1; ph += 0.05f) {
                Pose.compute(b, b.clips, clip, ph, a);
                for (float v : a) assertTrue(Float.isFinite(v), ClipSet.NAMES[clip]);
            }
        }
    }

    @Test
    void poseAllocatesNothing() throws IOException {
        BakeMeshTest.Ref r = BakeMeshTest.ref(BakeMeshTest.KINDS[2], 7);
        BakedBody b = r.baked();
        float[] out = new float[b.parts * 12];
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        float sink = 0;
        for (int i = 0; i < 50_000; i++) {
            Pose.compute(b, b.clips, i % ClipSet.COUNT, (i % 97) / 97f, ClipSet.WALK, 0.4f, 0.3f, ClipSet.HIT, 0.2f, 0.5f, 20, 10, out);
            sink += out[3];
        }
        long before = mx.getThreadAllocatedBytes(id);
        for (int i = 0; i < 10_000; i++) {
            Pose.compute(b, b.clips, i % ClipSet.COUNT, (i % 97) / 97f, ClipSet.WALK, 0.4f, 0.3f, ClipSet.HIT, 0.2f, 0.5f, 20, 10, out);
            sink += out[3];
        }
        long after = mx.getThreadAllocatedBytes(id);
        assertTrue(Float.isFinite(sink));
        assertEquals(0, after - before, "Pose.compute allocated");
    }
}
