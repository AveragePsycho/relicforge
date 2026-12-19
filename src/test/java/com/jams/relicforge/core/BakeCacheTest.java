package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W1: bakes are deterministic and thread-safe; the cache never blocks and keeps the recent ones. */
class BakeCacheTest {

    static long seed(int i) {
        BloomStrain[] s = BloomStrain.values();
        return new BloomKind(s[i % s.length], 1 + (i / s.length) % 3, (i / 18) % 2).stamp(i * 0x9E3779B97F4A7C15L + 11);
    }

    @Test
    void bakesAreIdenticalAcrossThreads() throws Exception {
        BodyPool pool = BakeMeshTest.pool();
        int n = 200;
        List<BakedBody> one = new ArrayList<>();
        for (int i = 0; i < n; i++) one.add(BakeCache.bake(pool, seed(i), true));
        ExecutorService ex = Executors.newFixedThreadPool(4);
        try {
            List<Future<BakedBody>> fs = new ArrayList<>();
            for (int i = n - 1; i >= 0; i--) {
                long s = seed(i);
                fs.add(ex.submit(() -> BakeCache.bake(pool, s, true)));
            }
            for (int i = 0; i < n; i++) same(one.get(n - 1 - i), fs.get(i).get());
        } finally {
            ex.shutdown();
        }
    }

    static void same(BakedBody a, BakedBody b) {
        assertEquals(a.seed, b.seed);
        assertArrayEquals(a.parent, b.parent);
        assertArrayEquals(a.bone, b.bone);
        assertArrayEquals(a.role, b.role);
        assertArrayEquals(a.base, b.base);
        assertArrayEquals(a.pivot, b.pivot);
        assertArrayEquals(a.restRot, b.restRot);
        assertEquals(a.rig, b.rig);
        assertArrayEquals(a.clips.rot, b.clips.rot);
        assertArrayEquals(a.clips.root, b.clips.root);
        for (BakedMesh[][] lv : new BakedMesh[][][]{{a.full, b.full}, {a.mid, b.mid}, {a.far, b.far}}) {
            for (int p = 0; p < a.parts; p++) {
                // Bit for bit (colour slots hold int bits).
                float[] x = lv[0][p].q, y = lv[1][p].q;
                assertEquals(x.length, y.length);
                for (int k = 0; k < x.length; k++) assertEquals(Float.floatToRawIntBits(x[k]), Float.floatToRawIntBits(y[k]));
                assertArrayEquals(lv[0][p].flags, lv[1][p].flags);
                assertArrayEquals(lv[0][p].src, lv[1][p].src);
            }
        }
    }

    @Test
    void cacheQueuesPumpsAndEvicts() throws IOException {
        BakeCache cache = new BakeCache(4, BakeMeshTest.pool(), 2);
        List<Runnable> jobs = new ArrayList<>();
        assertNull(cache.getOrQueue(seed(1)));
        assertNull(cache.getOrQueue(seed(2)));
        assertNull(cache.getOrQueue(seed(3)));
        assertEquals(3, cache.pending());
        cache.pump(jobs::add);
        assertEquals(2, jobs.size(), "at most two in flight");
        for (Runnable j : jobs) j.run();
        jobs.clear();
        cache.pump(jobs::add);
        assertNotNull(cache.getOrQueue(seed(1)));
        assertNotNull(cache.getOrQueue(seed(2)));
        assertNull(cache.getOrQueue(seed(3)), "still baking");
        for (Runnable j : jobs) j.run();
        jobs.clear();
        cache.pump(Runnable::run);
        BakedBody b3 = cache.getOrQueue(seed(3));
        assertNotNull(b3);
        assertFalse(b3.hasFull(), "mid and far first");
        cache.needFull(seed(3));
        cache.pump(Runnable::run);
        cache.pump(Runnable::run);
        assertTrue(cache.getOrQueue(seed(3)).hasFull());
        // Five seeds through four nodes: the least recently used goes.
        cache.getOrQueue(seed(2));
        cache.getOrQueue(seed(3));
        assertNull(cache.getOrQueue(seed(4)));
        assertNull(cache.getOrQueue(seed(5)));
        cache.pump(Runnable::run);
        cache.pump(Runnable::run);
        assertEquals(4, cache.size());
        assertNotNull(cache.getOrQueue(seed(2)));
        assertNotNull(cache.getOrQueue(seed(5)));
        assertNull(cache.getOrQueue(seed(1)), "seed 1 was dropped (and is queued again)");
        assertEquals(4, cache.size());
        // Many seeds through a small cache never break the table.
        for (int i = 0; i < 500; i++) {
            cache.getOrQueue(seed(i));
            if (i % 3 == 0) cache.pump(Runnable::run);
        }
        cache.pump(Runnable::run);
        assertTrue(cache.size() <= 4);
    }

    /**
     * More seeds than the cache holds, cycled: nothing queued is lost to a full queue or to stale entries of dropped
     * seeds, every seed asked for again and again ends baked, and lookups stay allocation-free.
     */
    @Test
    void manySeedsCycleThroughAndAllBake() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        int cap = 512, total = 2000, window = 400;
        long[] seeds = new long[total];
        for (int i = 0; i < total; i++) seeds[i] = seed(i) ^ ((long) i << 20);
        BakeCache cache = new BakeCache(cap, pool, 64);
        // Thrash first: 600 live seeds through 512 nodes for a while (the case that used to jam the queue for good).
        for (int round = 0; round < 40; round++) {
            for (int i = 0; i < 600; i++) cache.getOrQueue(seeds[(i + round * 37) % 600]);
            cache.pump(Runnable::run);
        }
        // Then windows of 400 sliding over all 2,000: each window, asked for every round, ends wholly baked.
        for (int start = 0; start + window <= total; start += 100) {
            int rounds = 0;
            while (true) {
                int ready = 0;
                for (int i = start; i < start + window; i++) if (cache.getOrQueue(seeds[i]) != null) ready++;
                if (ready == window) break;
                cache.pump(Runnable::run);
                assertTrue(++rounds < 200, "window at " + start + " stuck at " + ready + " of " + window + ", pending " + cache.pending());
            }
            if (start % 400 == 0) for (int i = start; i < start + 50; i++) cache.needFull(seeds[i]);
        }
        cache.pump(Runnable::run);
        cache.pump(Runnable::run);
        for (int i = total - 400; i < total - 350; i++) if (i % 400 < 50) assertTrue(cache.getOrQueue(seeds[i]).hasFull());
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        int hits = 0;
        for (int k = 0; k < 50; k++) for (int i = total - window; i < total; i++) if (cache.getOrQueue(seeds[i]) != null) hits++;
        long before = mx.getThreadAllocatedBytes(id);
        for (int k = 0; k < 50; k++) for (int i = total - window; i < total; i++) if (cache.getOrQueue(seeds[i]) != null) hits++;
        long after = mx.getThreadAllocatedBytes(id);
        assertEquals(100 * window, hits);
        assertEquals(0, after - before, "lookups allocated");
    }

    @Test
    void lookupsAllocateNothing() throws IOException {
        BakeCache cache = new BakeCache(64, BakeMeshTest.pool(), 4);
        long[] seeds = new long[32];
        for (int i = 0; i < 32; i++) seeds[i] = seed(i);
        for (int i = 0; i < 32; i++) cache.getOrQueue(seeds[i]);
        for (int k = 0; k < 20; k++) cache.pump(Runnable::run);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        int hits = 0;
        for (int i = 0; i < 100_000; i++) if (cache.getOrQueue(seeds[i & 31]) != null) hits++;
        long before = mx.getThreadAllocatedBytes(id);
        for (int i = 0; i < 100_000; i++) if (cache.getOrQueue(seeds[i & 31]) != null) hits++;
        long after = mx.getThreadAllocatedBytes(id);
        assertEquals(200_000, hits);
        assertEquals(0, after - before, "lookups allocated");
    }

    @Test
    void budgets() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        int warm = 300, n = 600;
        for (int i = 0; i < warm; i++) BakeCache.bake(pool, seed(i), true);
        long t = System.nanoTime();
        for (int i = 0; i < n; i++) BakeCache.bake(pool, seed(1000 + i), false);
        double lazy = (System.nanoTime() - t) / 1e6 / n;
        t = System.nanoTime();
        for (int i = 0; i < n; i++) BakeCache.bake(pool, seed(3000 + i), true);
        double full = (System.nanoTime() - t) / 1e6 / n;
        BakedBody b = BakeCache.bake(pool, seed(4), false);
        float[] out = new float[b.parts * 12];
        int calls = 2_000_000;
        float sink = 0;
        for (int i = 0; i < calls; i++) {
            Pose.compute(b, b.clips, ClipSet.WALK, (i & 1023) / 1024f, ClipSet.SPRINT, 0.25f, 0.4f, ClipSet.HIT, 0.3f, 0.5f, 10, 5, out);
            sink += out[7];
        }
        t = System.nanoTime();
        for (int i = 0; i < calls; i++) {
            Pose.compute(b, b.clips, ClipSet.WALK, (i & 1023) / 1024f, ClipSet.SPRINT, 0.25f, 0.4f, ClipSet.HIT, 0.3f, 0.5f, 10, 5, out);
            sink += out[7];
        }
        double pose = (System.nanoTime() - t) / (double) calls;
        assertTrue(Float.isFinite(sink));
        System.out.printf("bake far+mid %.3f ms (budget 8, off-thread), with full %.3f ms, Pose.compute %.0f ns for %d parts (budget 400), "
                + "1,000 bodies %.2f ms%n", lazy, full, pose, b.parts, pose * 1000 / 1e6);
        // Horde rework R3: mid and far are made from the full body now (budget ~8 ms off the render thread).
        assertTrue(lazy < 16, "far+mid bake " + lazy + " ms");
        assertTrue(full < 18, "full bake " + full + " ms");
        assertTrue(pose < 1200, "pose " + pose + " ns");
    }
}
