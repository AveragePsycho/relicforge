package com.jams.relicforge.core.crowd.gpu;

import com.jams.relicforge.core.bake.BakedBody;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Which GPU body models exist, and when they may be made or dropped (round 7). Flywheel 1.0 keeps every mesh in one
 * pool per engine (MeshPool) and rewrites and re-uploads the WHOLE pool on the frame any mesh is added or removed
 * (MeshPool.flush, uploadAll), Create's meshes included. A model made per body and tier as bodies stream in and out
 * kept that pool dirty most frames (Jams's spark, 2026-12-20: 23.6% of the render thread). So models change only on a
 * step frame, at most one every {@link #STEP_FRAMES} frames ({@link #BUSY_STEP_FRAMES} while many bodies wait): a body
 * whose model isn't there yet is drawn by the CPU emitter until the next step, nothing pops. Models no body has used for
 * {@link #GRACE} frames, models superseded by a new bake, and the least recently used past {@link #POOL_CAP} vertices go
 * in the same step.
 *
 * <p>Pure bookkeeping (no Flywheel type): the GPU backend hangs its model and instances on {@link #payload}, and the
 * offline bench runs the same ledger. No allocation in steady state.
 */
public final class ModelLedger {
    /** Frames between steps (about 1 s at 120 fps), and while more than {@link #BUSY} bodies wait. */
    public static final int STEP_FRAMES = 120, BUSY_STEP_FRAMES = 30, BUSY = 24;
    /** Unused frames before a model goes (about 10 s at 120 fps: turning back or a tier change costs nothing). */
    public static final int GRACE = 1200;
    /** Our vertices kept in the pool at most (each rewrite copies them all). */
    public static final int POOL_CAP = 400_000;
    /** Models made, and their vertices, in one step. */
    public static final int STEP_CREATES = 128, STEP_VERTS = 120_000;
    /** Models dropped in one step past the dead and the expired (least recently used, over the cap). */
    public static final int STEP_EVICT = 64;

    /** Sized up front: a fastutil map shrinks (allocates) on removal below its starting size. */
    private final Long2IntOpenHashMap byKey = new Long2IntOpenHashMap(4096);
    private int cap = 64, top, nFree;
    private int[] free = new int[64];
    private long[] key = new long[64];
    private BakedBody[] body = new BakedBody[64];
    private Object[] mesh = new Object[64];
    private int[] verts = new int[64], lastUsed = new int[64];
    private boolean[] live = new boolean[64], dead = new boolean[64], isDoomedF = new boolean[64];
    private Object[] payload = new Object[64];
    private int[] doomed = new int[64];
    private int nDoomed;

    private int frame, lastStep = Integer.MIN_VALUE / 2;
    private boolean step;
    private int createsLeft, vertsLeft, waiting, waitingLast;

    /** Our vertices in the pool now (live and superseded models). */
    public int poolVerts;
    /** Counts: steps since start, and this frame's models made, dropped, bodies waiting and vertices rewritten. */
    public long steps;
    public int made, dropped, rewritten;

    public ModelLedger() {
        byKey.defaultReturnValue(-1);
    }

    /** Start of a frame: whether it is a step frame. */
    public void begin(int frameNo) {
        frame = frameNo;
        waitingLast = waiting;
        waiting = 0;
        made = dropped = rewritten = 0;
        int every = waitingLast > BUSY ? BUSY_STEP_FRAMES : STEP_FRAMES;
        boolean due = frame - lastStep >= every
                && (waitingLast > 0 || nDead > 0 || poolVerts > POOL_CAP || frame - lastStep >= STEP_FRAMES * 4);
        step = due;
        if (step) {
            lastStep = frame;
            createsLeft = STEP_CREATES;
            vertsLeft = STEP_VERTS;
        }
    }

    private int nDead;

    /** Whether this is a step frame (models may be made and dropped). */
    public boolean stepping() {
        return step;
    }

    /**
     * The model of {@code agentId} at {@code tier} (the tier its mesh is, after BodyEmitter.drawTier) made of
     * {@code meshes} (BodyEmitter.meshes: compared by identity, so a body whose full bake came in keeps its mid and far
     * models, which share their meshes) from {@code b}:
     * its handle, or -1 when it isn't there and can't be made this frame (the body waits on the CPU path). A handle whose
     * {@link #payload} is null was made just now. Another body at the same key supersedes the old model (it goes at
     * the next step; the backend hides its instances meanwhile).
     */
    public int use(int agentId, int tier, Object meshes, BakedBody b, int nVerts) {
        long k = (long) agentId << 2 | tier;
        superseded = -1;
        int h = byKey.get(k);
        if (h >= 0) {
            if (mesh[h] == meshes) {
                lastUsed[h] = frame;
                return h;
            }
            byKey.remove(k);
            dead[h] = true;
            nDead++;
            superseded = h;
        }
        if (!step || createsLeft <= 0 || vertsLeft < nVerts) {
            waiting++;
            return -1;
        }
        h = nFree > 0 ? free[--nFree] : top++;
        if (h >= cap) grow();
        key[h] = k;
        body[h] = b;
        mesh[h] = meshes;
        verts[h] = nVerts;
        lastUsed[h] = frame;
        live[h] = true;
        dead[h] = false;
        payload[h] = null;
        byKey.put(k, h);
        createsLeft--;
        vertsLeft -= nVerts;
        poolVerts += nVerts;
        made++;
        return h;
    }

    /** The model the last {@link #use} superseded (its instances are to be hidden now), or -1. */
    public int superseded = -1;

    public boolean isDead(int h) {
        return dead[h];
    }

    public Object payload(int h) {
        return payload[h];
    }

    public void payload(int h, Object p) {
        payload[h] = p;
    }

    /** Whether a handle is in use (live or superseded, not yet dropped). */
    public boolean exists(int h) {
        return h >= 0 && h < top && live[h];
    }

    /** Handles in use are below this. */
    public int top() {
        return top;
    }

    public int lastUsed(int h) {
        return lastUsed[h];
    }

    /**
     * End of a frame: on a step, the models to drop (superseded, unused for {@link #GRACE}, then the least recently used
     * while over {@link #POOL_CAP}), read with {@link #doomed(int)} and then released with {@link #release()}.
     * Returns how many.
     */
    public int end() {
        nDoomed = 0;
        if (!step) return 0;
        int over = poolVerts - POOL_CAP;
        for (int h = 0; h < top; h++) {
            if (!live[h]) continue;
            if (dead[h] || frame - lastUsed[h] > GRACE) {
                doom(h);
                over -= verts[h];
            }
        }
        for (int e = 0; e < STEP_EVICT && over > 0; e++) {
            int best = -1;
            for (int h = 0; h < top; h++) {
                if (!live[h] || isDoomed(h) || lastUsed[h] >= frame) continue;
                if (best < 0 || lastUsed[h] < lastUsed[best]) best = h;
            }
            if (best < 0) break;
            doom(best);
            over -= verts[best];
        }
        if (made > 0 || nDoomed > 0) {
            steps++;
            rewritten = poolVerts;
            for (int i = 0; i < nDoomed; i++) rewritten -= verts[doomed[i]];
        }
        return nDoomed;
    }

    private void doom(int h) {
        if (nDoomed == doomed.length) doomed = java.util.Arrays.copyOf(doomed, nDoomed * 2);
        doomed[nDoomed++] = h;
        isDoomedF[h] = true;
    }

    private boolean isDoomed(int h) {
        return isDoomedF[h];
    }

    public int doomed(int i) {
        return doomed[i];
    }

    /** Frees the handles {@link #end} doomed (after the backend deleted what hung on them). */
    public void release() {
        for (int i = 0; i < nDoomed; i++) {
            int h = doomed[i];
            isDoomedF[h] = false;
            if (!live[h]) continue;
            if (dead[h]) nDead--;
            else if (byKey.get(key[h]) == h) byKey.remove(key[h]);
            live[h] = false;
            dead[h] = false;
            body[h] = null;
            mesh[h] = null;
            payload[h] = null;
            poolVerts -= verts[h];
            dropped++;
            if (nFree == free.length) free = java.util.Arrays.copyOf(free, nFree * 2);
            free[nFree++] = h;
        }
        nDoomed = 0;
    }

    /** Forgets everything (Flywheel took its instances down with the old context). */
    public void clear() {
        byKey.clear();
        for (int h = 0; h < top; h++) {
            body[h] = null;
            mesh[h] = null;
            payload[h] = null;
            live[h] = dead[h] = isDoomedF[h] = false;
        }
        top = nFree = nDoomed = nDead = 0;
        poolVerts = 0;
    }

    /** Bodies that wanted a model this frame and drew on the CPU instead. */
    public int waiting() {
        return waiting;
    }

    private void grow() {
        int c = cap * 2;
        key = java.util.Arrays.copyOf(key, c);
        body = java.util.Arrays.copyOf(body, c);
        mesh = java.util.Arrays.copyOf(mesh, c);
        verts = java.util.Arrays.copyOf(verts, c);
        lastUsed = java.util.Arrays.copyOf(lastUsed, c);
        live = java.util.Arrays.copyOf(live, c);
        dead = java.util.Arrays.copyOf(dead, c);
        isDoomedF = java.util.Arrays.copyOf(isDoomedF, c);
        payload = java.util.Arrays.copyOf(payload, c);
        cap = c;
    }
}
