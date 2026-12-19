package com.jams.relicforge.core;

import com.jams.relicforge.client.crowd.hero.HeroCarve;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.hero.HeroRig;
import com.jams.relicforge.core.crowd.hero.HeroSet;
import com.jams.relicforge.core.crowd.hero.Rigid;
import com.jams.relicforge.core.horde.AgentEvents;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W6: heroes planted on steps, folded away from walls, carved where hit; no allocation. */
class CrowdHeroSetTest {
    /** A world of flat ground, a step under +Z, a wall past a line. */
    static final class World implements HeroSet.Blocks {
        double floor = 64, step = 64, stepFromZ = 0.5, wallFromZ = 99, wallTop = 0, ceiling = 999;

        @Override
        public double ground(double x, double y, double z, double down) {
            double g = z > stepFromZ ? step : floor;
            return g <= y + 1e-4 && g >= y - down ? g : Double.NaN;
        }

        @Override
        public boolean solid(double x, double y, double z) {
            return y < floor || z > wallFromZ && y < wallTop || y > ceiling;
        }

        @Override
        public boolean prey(double x, double y, double z, double r, double[] out3) {
            return false;
        }
    }

    static BakedBody body() throws IOException {
        return BakeMeshTest.ref(BakeMeshTest.KINDS[1], 7).baked();
    }

    static CrowdBodies one(BakedBody b) {
        CrowdBodies cb = new CrowdBodies();
        int s = cb.add(1, 2);
        cb.px[s] = 0.5;
        cb.py[s] = 64;
        cb.pz[s] = 0.5;
        cb.pyaw[s] = 0;   // facing +X: its right (+X in body space) is world +Z
        cb.d2[s] = 9;
        cb.body[s] = b;
        return cb;
    }

    /** Runs frames and ticks until the eased values settle; returns the world matrices of the last frame. */
    static float[] settle(HeroSet set, CrowdBodies cb, BakedBody b, World w, int clip) {
        float[] world = new float[b.parts * 12];
        for (int i = 0; i < 30; i++) {
            set.begin(i);
            Pose.compute(b, b.clips, clip, 0, world);
            assertTrue(set.adjust(cb, 0, b, world, clip, i));
            set.tick(w, i);
        }
        set.begin(30);
        Pose.compute(b, b.clips, clip, 0, world);
        set.adjust(cb, 0, b, world, clip, 30);
        return world;
    }

    static float soleY(HeroRig r, float[] world, int f) {
        float[] s = new float[3], o = new float[3];
        r.sole(f, s);
        Rigid.point(world, r.legLower(f), s[0], s[1], s[2], o, 0);
        return o[1];
    }

    @Test
    void plantsFeetOnAStep() throws IOException {
        BakedBody b = body();
        float pxPerBlock = 16 / b.scale;
        // Flat: nothing moves.
        HeroSet set = new HeroSet();
        CrowdBodies cb = one(b);
        World flat = new World();
        float[] still = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, still);
        float[] w0 = settle(set, cb, b, flat, ClipSet.IDLE_STAND);
        assertArrayEquals(still, w0, 1e-4f, "flat ground leaves the clip alone");
        // Right foot on a step half a block up.
        set = new HeroSet();
        World stair = new World();
        stair.step = 64.5;
        float[] w1 = settle(set, cb, b, stair, ClipSet.IDLE_STAND);
        HeroRig r = set.rig(1);
        assertEquals(64.5, r.ground(1), 1e-9);
        assertEquals(64, r.ground(0), 1e-9);
        assertEquals(soleY(r, still, 1) + 0.5f * pxPerBlock, soleY(r, w1, 1), 0.5f, "right foot on the step");
        assertEquals(soleY(r, still, 0), soleY(r, w1, 0), 0.5f, "left foot where it was");
        assertEquals(0, r.drop, 1e-4f);
        // Left foot over a dip 0.3 down: the hips drop, the left foot reaches down, the right stays on its ground.
        set = new HeroSet();
        World dip = new World();
        dip.floor = 63.7;
        dip.step = 64;
        float[] w2 = settle(set, cb, b, dip, ClipSet.IDLE_STAND);
        r = set.rig(1);
        assertEquals(0.3f * pxPerBlock, r.drop, 0.05f);
        assertEquals(soleY(r, still, 0) - 0.3f * pxPerBlock, soleY(r, w2, 0), 0.5f, "left foot in the dip");
        assertEquals(soleY(r, still, 1), soleY(r, w2, 1), 0.5f, "right foot stays");
        // Past the range (a full block up): the clip is left alone.
        set = new HeroSet();
        World cliff = new World();
        cliff.step = 65;
        float[] w3 = settle(set, cb, b, cliff, ClipSet.IDLE_STAND);
        assertArrayEquals(still, w3, 1e-4f);
        // Crawling bodies are left alone.
        set = new HeroSet();
        float[] crawl = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.CRAWL, 0, crawl);
        assertArrayEquals(crawl, settle(set, cb, b, stair, ClipSet.CRAWL), 1e-4f);
    }

    @Test
    void foldsAnArmAwayFromAWall() throws IOException {
        BakedBody b = body();
        HeroSet set = new HeroSet();
        CrowdBodies cb = one(b);
        World wall = new World();
        wall.wallFromZ = 0.62;   // a wall just right of the body (its right arm hangs about 6 px out)
        wall.wallTop = 70;
        settle(set, cb, b, wall, ClipSet.LUNGE);
        HeroRig r = set.rig(1);
        assertEquals(0, r.armStep(0), "left arm is clear");
        assertTrue(r.armStep(1) > 0, "right arm folds in");
        // A low ceiling: the head pitches down.
        set = new HeroSet();
        World low = new World();
        low.ceiling = 64 + b.height * 0.85;
        settle(set, cb, b, low, ClipSet.IDLE_STAND);
        assertTrue(set.rig(1).headStep() > 0, "head ducks");
    }

    @Test
    void onlyTheNearestEightWithinTwelve() throws IOException {
        BakedBody b = body();
        HeroSet set = new HeroSet();
        CrowdBodies cb = new CrowdBodies();
        for (int i = 0; i < 12; i++) {
            int s = cb.add(100 + i, 2);
            cb.px[s] = i;
            cb.py[s] = 64;
            cb.d2[s] = i * i;
        }
        float[] world = new float[b.parts * 12];
        set.begin(0);
        int n = 0;
        for (int s = 0; s < 12; s++) {
            Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, world);
            if (set.adjust(cb, s, b, world, ClipSet.IDLE_STAND, 0)) n++;
        }
        assertEquals(HeroSet.MAX_HEROES, n);
        cb.d2[0] = 13 * 13;
        set.begin(1);
        assertFalse(set.adjust(cb, 0, b, world, ClipSet.IDLE_STAND, 1), "past 12 blocks");
    }

    @Test
    void framesAndTicksAllocateNothing() throws IOException {
        BakedBody b = body();
        HeroSet set = new HeroSet();
        CrowdBodies cb = one(b);
        World w = new World();
        w.step = 64.4;
        w.wallFromZ = 0.62;
        w.wallTop = 70;
        float[] world = new float[b.parts * 12];
        int[] clips = {ClipSet.WALK, ClipSet.IDLE_STAND, ClipSet.LUNGE};
        for (int i = 0; i < 40_000; i++) run(set, cb, b, w, world, clips[i % 3], i);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long t = Thread.currentThread().getId();
        // Steady state is 0 bytes. A JIT recompile landing inside the window can show once as a few hundred bytes in
        // one call (seen: 72-856 B, at a random call, about one run in three, never twice); a real per-frame allocation
        // shows in every window. So: up to three windows of 10,000 calls, one must be clean.
        long n0 = System.nanoTime();
        long bytes = -1;
        for (int win = 0; win < 3 && bytes != 0; win++) {
            bytes = 0;
            int from = 40_000 + win * 10_000;
            for (int i = from; i < from + 10_000; i++) {
                long a0 = mx.getThreadAllocatedBytes(t);
                run(set, cb, b, w, world, clips[i % 3], i);
                bytes += mx.getThreadAllocatedBytes(t) - a0;
            }
        }
        long ns = (System.nanoTime() - n0) / 3;
        assertEquals(0, bytes);
        System.out.printf("hero frame+tick (pose included): %.2f us a body%n", ns / 10_000 / 1000.0);
        // Split: Pose alone, Pose + adjust, tick alone (one hero), over a stair and a wall.
        long p0 = System.nanoTime();
        for (int i = 0; i < 20_000; i++) Pose.compute(b, b.clips, clips[i % 3], (i % 16) / 16f, world);
        long pose = System.nanoTime() - p0;
        p0 = System.nanoTime();
        for (int i = 0; i < 20_000; i++) {
            set.begin(20_000 + i);
            Pose.compute(b, b.clips, clips[i % 3], (i % 16) / 16f, world);
            set.adjust(cb, 0, b, world, clips[i % 3], 20_000 + i);
        }
        long adjust = System.nanoTime() - p0 - pose;
        p0 = System.nanoTime();
        for (int i = 0; i < 20_000; i++) set.tick(w, i);
        long tick = System.nanoTime() - p0;
        System.out.printf("hero adjust %.2f us a body a frame (8 heroes: %.3f ms), tick %.2f us a hero (8: %.3f ms)%n",
                adjust / 20_000 / 1000.0, adjust / 20_000 * 8 / 1e6, tick / 20_000 / 1000.0, tick / 20_000 * 8 / 1e6);
    }

    private static void run(HeroSet set, CrowdBodies cb, BakedBody b, World w, float[] world, int clip, int i) {
        set.begin(i * 0.5f);
        Pose.compute(b, b.clips, clip, (i % 16) / 16f, world);
        set.adjust(cb, 0, b, world, clip, i * 0.5f);
        if ((i & 1) == 0) set.tick(w, i / 2);
    }

    @Test
    void carvesHitsIntoTheFullMesh() throws IOException {
        BakedBody b = body();
        int chest = AgentEvents.hit(0, 1, 20, 5);
        int arm = AgentEvents.hit(AgentEvents.LOST_ARM_L, 6, 18, 2);
        for (int i = 0; i < 3; i++) HeroCarve.carve(b, new int[]{chest, arm}, 0, i);
        long n0 = System.nanoTime();
        BakedBody c = HeroCarve.carve(b, new int[]{chest, arm}, 0, 1);
        System.out.printf("hero carve job (2 blows, off the render thread): %.2f ms%n", (System.nanoTime() - n0) / 1e6);
        assertEquals(b.parts, c.parts);
        assertSame(b.clips, c.clips);
        assertSame(b.mid, c.mid);
        int carvedQuads = 0, changed = 0;
        for (int p = 0; p < b.parts; p++) {
            BakedMesh m = c.full[p];
            if (m != b.full[p]) changed++;
            for (int i = 0; i < m.quads; i++) {
                if ((m.src[i] >> 3 & 0x1FFF) == HeroCarve.CARVED_CUBE) carvedQuads++;
            }
            for (float v : m.q) assertFalse(Float.isNaN(v));
        }
        assertTrue(changed >= 1 && carvedQuads > 0, "changed " + changed + " carved " + carvedQuads);
        // A lost arm: a socket carved into the trunk.
        BakedBody s = HeroCarve.carve(b, new int[0], AgentEvents.LOST_ARM_R, 2);
        int trunk = b.part(BakedBody.CHEST) >= 0 ? b.part(BakedBody.CHEST) : b.part(BakedBody.TORSO);
        boolean any = false;
        for (int p = 0; p < b.parts; p++) if (s.full[p] != b.full[p]) any = true;
        assertTrue(any, "socket carved (trunk part " + trunk + ")");
    }
}
