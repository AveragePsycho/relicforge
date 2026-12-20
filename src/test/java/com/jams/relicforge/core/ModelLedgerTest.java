package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round 7/7b: GPU body models change only on step frames, and a step comes only when bodies wait for a model, so
 * Flywheel's whole-pool rewrite runs only when our set of models really changes.
 */
class ModelLedgerTest {
    private static final Object A = new Object(), B = new Object();
    private int f = 1;

    /** Frames until the model is made (the body waits on the CPU meanwhile); its handle. */
    private int make(ModelLedger l, int id, int tier, Object mesh, int verts) {
        for (int tries = 0; tries < 1000; tries++) {
            l.begin(f++);
            int h = l.use(id, tier, mesh, null, verts);
            l.end();
            l.release();
            if (h >= 0) {
                if (l.payload(h) == null) l.payload(h, "model");
                return h;
            }
        }
        throw new AssertionError("never made");
    }

    @Test
    void modelsAreMadeOnlyOnStepFramesAndKept() {
        ModelLedger l = new ModelLedger();
        l.begin(f++);   // nothing waits: no step
        assertFalse(l.stepping());
        assertEquals(-1, l.use(7, Governor.FULL, A, null, 500));
        l.end();
        l.release();
        l.begin(f++);   // a body waited: a step
        assertTrue(l.stepping());
        int h = l.use(7, Governor.FULL, A, null, 500);
        assertTrue(h >= 0);
        assertNull(l.payload(h));
        l.payload(h, "model");
        l.end();
        l.release();
        // Later frames: the same model, no step; a new one waits until the next step.
        int made = 0, waited = 0, steps = 0;
        for (int end = f + ModelLedger.STEP_FRAMES * 3; f < end; f++) {
            l.begin(f);
            if (l.stepping()) steps++;
            assertEquals(h, l.use(7, Governor.FULL, A, null, 500));
            int g = l.use(8, Governor.FULL, B, null, 400);
            if (g < 0) waited++;
            else if (l.payload(g) == null) { made++; l.payload(g, "model"); }
            l.end();
            l.release();
        }
        assertEquals(1, made, "made once, on a step");
        assertTrue(waited > 0 && waited <= ModelLedger.STEP_FRAMES, "waited " + waited);
        assertEquals(1, steps);
    }

    @Test
    void midDrawsTheFullModelAndFarHasItsOwn() {
        assertEquals(Governor.FAR, ModelLedger.modelTier(null, Governor.FAR));
        ModelLedger l = new ModelLedger();
        int h = make(l, 7, Governor.FULL, A, 500);
        // MID and FULL share a slot: the same mesh is the same model.
        l.begin(f++);
        assertEquals(h, l.use(7, Governor.MID, A, null, 500));
        int far = l.use(7, Governor.FAR, B, null, 100);
        assertEquals(-1, far, "FAR is another model (made on a step)");
        assertEquals(-1, l.superseded);
        l.end();
        l.release();
    }

    @Test
    void aNewBakeSupersedesAndTheOldGoesInTheStepThatMakesTheNew() {
        ModelLedger l = new ModelLedger();
        int h = make(l, 7, Governor.FULL, A, 500);
        assertEquals(500, l.poolVerts);
        l.begin(f++);
        assertEquals(-1, l.use(7, Governor.FULL, B, null, 600));
        assertEquals(h, l.superseded);
        l.end();
        l.release();
        int g = -1;
        while (g < 0 && f < 1000) {
            l.begin(f++);
            g = l.use(7, Governor.FULL, B, null, 600);
            int k = l.end();
            if (g >= 0) assertEquals(1, k, "the old model goes in the same step");
            l.release();
        }
        assertTrue(g >= 0);
        assertEquals(600, l.poolVerts);
    }

    @Test
    void aStableCrowdNeverStepsAndSteadyFramesAllocateNothing() {
        ModelLedger l = new ModelLedger();
        Object[] meshes = new Object[51];
        for (int i = 0; i < meshes.length; i++) meshes[i] = new Object();
        l.begin(f++);
        for (int i = 0; i < 50; i++) assertEquals(-1, l.use(i, Governor.FULL, meshes[i], null, 100));
        l.end();
        l.release();
        l.begin(f++);
        for (int i = 0; i < 50; i++) l.payload(l.use(i, Governor.FULL, meshes[i], null, 100), "m");
        l.end();
        l.release();
        assertEquals(5000, l.poolVerts);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        // Only the first 10 keep being drawn (the player turned away from the rest): nothing changes, no step.
        long a0 = 0, steps0 = l.steps;
        int start = f;
        int frames = ModelLedger.GRACE + ModelLedger.STEP_FRAMES * 5;
        for (; f < start + frames; f++) {
            if (f == start + 400) a0 = mx.getCurrentThreadAllocatedBytes();
            l.begin(f);
            for (int i = 0; i < 10; i++) assertTrue(l.use(i, Governor.FULL, meshes[i], null, 100) >= 0);
            l.end();
            l.release();
        }
        assertEquals(steps0, l.steps, "a stable crowd makes no step");
        assertEquals(5000, l.poolVerts, "unused models stay until a step happens anyway");
        // Nothing a frame (the JIT's own few hundred bytes while it compiles are below a byte a frame).
        long bytes = mx.getCurrentThreadAllocatedBytes() - a0;
        assertTrue(bytes < frames - 400, bytes + " B over " + (frames - 400) + " frames");
        // A newcomer: its step also takes the 40 long-unused models.
        make(l, 50, Governor.FULL, meshes[50], 100);
        assertEquals(1100, l.poolVerts);
        assertEquals(steps0 + 1, l.steps);
    }

    @Test
    void atTheCapOnlyIdleModelsAreEvictedAndDrawnOnesStay() {
        ModelLedger l = new ModelLedger();
        int big = ModelLedger.POOL_CAP / 4;
        while (big > ModelLedger.STEP_VERTS) big /= 2;
        int n = ModelLedger.POOL_CAP / big;
        assertEquals(ModelLedger.POOL_CAP, n * big, "the test fills the pool exactly");
        Object[] m = new Object[n + 1];
        for (int i = 0; i <= n; i++) m[i] = new Object();
        for (int i = 0; i < n; i++) make(l, i, Governor.FULL, m[i], big);
        assertEquals(ModelLedger.POOL_CAP, l.poolVerts);
        // All are drawn every frame: the newcomer waits (on the CPU) rather than evict one in use.
        for (int k = 0; k < ModelLedger.STEP_FRAMES * 3; k++, f++) {
            l.begin(f);
            for (int i = 0; i < n; i++) assertTrue(l.use(i, Governor.FULL, m[i], null, big) >= 0);
            assertEquals(-1, l.use(n, Governor.FULL, m[n], null, big));
            assertEquals(0, l.end());
            l.release();
        }
        // Body 0 leaves the view: once it has been idle a while, the newcomer takes its room in one step.
        int h = -1, evicted = 0;
        for (int k = 0; k < ModelLedger.STEP_FRAMES * 3 && h < 0; k++, f++) {
            l.begin(f);
            for (int i = 1; i < n; i++) assertTrue(l.use(i, Governor.FULL, m[i], null, big) >= 0);
            h = l.use(n, Governor.FULL, m[n], null, big);
            evicted += l.evicted;
            l.end();
            l.release();
        }
        assertTrue(h >= 0);
        assertEquals(1, evicted);
        assertEquals(ModelLedger.POOL_CAP, l.poolVerts);
    }

    @Test
    void theDirectLedgerMakesNextFrameAndDropsAtOnce() {
        ModelLedger l = ModelLedger.direct();
        l.begin(f++);
        assertEquals(-1, l.use(7, Governor.FULL, A, null, 500));
        l.end();
        l.release();
        l.begin(f++);
        int h = l.use(7, Governor.FULL, A, null, 500);
        assertTrue(h >= 0, "made the next frame");
        l.payload(h, "m");
        l.end();
        l.release();
        // A new bake: the old model goes the next frame, with nothing else happening.
        l.begin(f++);
        assertEquals(-1, l.use(7, Governor.FULL, B, null, 600));
        l.end();
        l.release();
        l.begin(f++);
        int k = l.end();
        assertEquals(1, k, "the superseded model goes at once");
        assertEquals(h, l.doomed(0));
        l.release();
        assertEquals(0, l.poolVerts);
        // More than a frame's worth waits for the next frames.
        int made = 0;
        for (int i = 0; i < 4; i++) {
            l.begin(f++);
            for (int id = 100; id < 200; id++) {
                int g = l.use(id, Governor.FULL, new Object[]{id}, null, 1000);
                if (g >= 0 && l.payload(g) == null) { made++; l.payload(g, "m"); }
            }
            l.end();
            l.release();
        }
        assertTrue(made > 0 && made <= 3 * ModelLedger.DIRECT_FRAME_VERTS / 1000, "made " + made);
    }
}
