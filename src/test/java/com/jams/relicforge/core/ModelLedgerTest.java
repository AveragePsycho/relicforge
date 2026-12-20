package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Round 7: GPU body models change only on step frames, so Flywheel's whole-pool rewrite runs rarely. */
class ModelLedgerTest {
    private static final Object A = new Object(), B = new Object();

    @Test
    void modelsAreMadeOnlyOnStepFramesAndKept() {
        ModelLedger l = new ModelLedger();
        int f = 1;
        l.begin(f);   // the first frame is a step (nothing made yet, so due at once)
        assertTrue(l.stepping());
        int h = l.use(7, 0, A, null, 500);
        assertTrue(h >= 0);
        assertNull(l.payload(h));
        l.payload(h, "model");
        l.end();
        l.release();
        // Later frames: the same model, no step needed; a new one waits until the next step.
        int made = 0, waited = 0, steps = 0;
        for (f = 2; f < 2 + ModelLedger.STEP_FRAMES * 3; f++) {
            l.begin(f);
            if (l.stepping()) steps++;
            assertEquals(h, l.use(7, 0, A, null, 500));
            int g = l.use(8, 0, B, null, 400);
            if (g < 0) waited++;
            else if (l.payload(g) == null) { made++; l.payload(g, "model"); }
            l.end();
            l.release();
        }
        assertEquals(1, made, "made once, on a step");
        assertTrue(waited > 0 && waited < ModelLedger.BUSY_STEP_FRAMES + ModelLedger.STEP_FRAMES);
        assertTrue(steps <= 2, "steps " + steps);
    }

    @Test
    void aNewBakeSupersedesAndTheOldGoesOnTheNextStep() {
        ModelLedger l = new ModelLedger();
        l.begin(1);
        int h = l.use(7, 0, A, null, 500);
        l.payload(h, "a");
        l.end();
        l.release();
        assertEquals(500, l.poolVerts);
        l.begin(2);
        assertEquals(-1, l.use(7, 0, B, null, 600));
        assertEquals(h, l.superseded);
        l.end();
        l.release();
        int f = 3;
        int g = -1;
        while (g < 0 && f < 1000) {
            l.begin(f++);
            g = l.use(7, 0, B, null, 600);
            int k = l.end();
            if (g >= 0) assertEquals(1, k, "the old model goes in the same step");
            l.release();
        }
        assertTrue(g >= 0);
        assertEquals(600, l.poolVerts);
    }

    @Test
    void unusedModelsGoAfterTheGraceAndSteadyFramesAllocateNothing() {
        ModelLedger l = new ModelLedger();
        Object[] meshes = new Object[50];
        for (int i = 0; i < meshes.length; i++) meshes[i] = new Object();
        l.begin(1);
        for (int i = 0; i < 50; i++) l.payload(l.use(i, 0, meshes[i], null, 100), "m");
        l.end();
        l.release();
        assertEquals(5000, l.poolVerts);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        // Only the first 10 keep being drawn.
        long a0 = 0;
        for (int f = 2; f < ModelLedger.GRACE + ModelLedger.STEP_FRAMES * 5; f++) {
            if (f == 400) a0 = mx.getCurrentThreadAllocatedBytes();
            l.begin(f);
            for (int i = 0; i < 10; i++) assertTrue(l.use(i, 0, meshes[i], null, 100) >= 0);
            l.end();
            l.release();
        }
        assertEquals(1000, l.poolVerts);
        // Nothing a frame (the JIT's own few hundred bytes while it compiles are below a byte a frame).
        long frames = ModelLedger.GRACE + ModelLedger.STEP_FRAMES * 5 - 400;
        long bytes = mx.getCurrentThreadAllocatedBytes() - a0;
        assertTrue(bytes < frames, bytes + " B over " + frames + " frames");
    }
}
