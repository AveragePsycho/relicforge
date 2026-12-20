package com.jams.relicforge.core.crowd.gpu;

import com.jams.relicforge.core.bake.BakedBody;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Which GPU body models exist, and when they may be made or dropped (round 7). Flywheel 1.0 keeps every mesh in one
 * pool per engine (MeshPool) and rewrites and re-uploads the WHOLE pool on the frame any mesh is added or removed
 * (MeshPool.flush, uploadAll), Create's meshes included. A model made per body and tier as bodies stream in and out
 * kept that pool dirty most frames (Jams's spark, 2026-12-20: 23.6% of the render thread).
 *
 * <p>So (round 7b) the set changes only when it must: a step happens only when bodies are waiting for a model, at most
 * one every {@link #STEP_FRAMES} frames ({@link #BUSY_STEP_FRAMES} while many wait); a body whose model isn't there yet
 * is drawn by the CPU emitter until then, nothing pops. A body has at most two models, its own mesh (FULL, or its mid
 * until the full bake comes) and its FAR mesh ({@link #modelTier}): MID draws the full model. Nothing is dropped on its
 * own: superseded models and models unused for {@link #GRACE} go only in a step that adds models anyway (the pool is
 * rewritten then whatever), and a model in use is evicted only to make room at {@link #POOL_CAP}, least recently used
 * first and only one not drawn for {@link #IDLE} frames (any not drawn last frame when more than {@link #BUSY} bodies
 * wait: a crowd bigger than the pool), in that same step. A standing or turning player with a stable
 * crowd makes no step at all.
 *
 * <p>Pure bookkeeping (no Flywheel type): the GPU backend hangs its model and instances on {@link #payload}, and the
 * offline bench runs the same ledger. No allocation in steady state.
 */
public final class ModelLedger {
    /** Frames between steps (about 1 s at 120 fps), and while more than {@link #BUSY} bodies wait. */
    public static final int STEP_FRAMES = 120, BUSY_STEP_FRAMES = 30, BUSY = 24;
    /** Unused frames after which a model goes with the next step (about 10 s at 120 fps). */
    public static final int GRACE = 1200;
    /** Frames a model must have gone undrawn before it is evicted for room (about 1 s). */
    public static final int IDLE = 120;
    /** Our vertices kept in the pool at most (each rewrite copies them all, 36 bytes each): above what the governor
     *  draws on the GPU (CrowdFrame.GPU_VERTS 600k) so every drawn body has room, with FAR models and some kept. */
    public static final int POOL_CAP = 900_000;
    /** Models made, and their vertices, in one step. */
    public static final int STEP_CREATES = 256, STEP_VERTS = 200_000;
    /** Models evicted for room in one step. */
    public static final int STEP_EVICT = 256;
    /** Bytes a vertex takes in Flywheel's pool (InternalVertex: FullVertexView, 36). */
    public static final int VERTEX_BYTES = 36;

    /** The tier a body's GPU model is at: FAR for FAR, else its own mesh (FULL, or MID until the full bake comes). */
    public static int modelTier(BakedBody b, int tier) {
        if (tier == com.jams.relicforge.core.crowd.Governor.FAR) return tier;
        return b.full != null ? com.jams.relicforge.core.crowd.Governor.FULL : com.jams.relicforge.core.crowd.Governor.MID;
    }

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
    private int createsLeft, vertsLeft, waiting, waitingLast, waitingVerts, waitingVertsLast;

    /** Our vertices in the pool now (live and superseded models). */
    public int poolVerts;
    /** Counts: steps since start, and this frame's models made, dropped, evicted for room, and vertices rewritten. */
    public long steps;
    public int made, dropped, evicted, rewritten;

    /** Round 7c, the Direct path's own buffer: vertices kept at most, and made a frame (28 bytes each: under 1 MB). */
    public static final int DIRECT_CAP = 2_000_000, DIRECT_FRAME_VERTS = 32_000, DIRECT_FRAME_CREATES = 64;

    private final int every, busyEvery, limit, stepCreates, stepVerts;
    /** Drops cost nothing (the Direct path's buffer): superseded and expired models go at once, not with a step. */
    private final boolean eager;
    private int lastScan = Integer.MIN_VALUE / 2;

    /** The Flywheel path's ledger: grouped steps, so its whole-pool rewrite runs only when our set changes. */
    public ModelLedger() {
        this(STEP_FRAMES, BUSY_STEP_FRAMES, POOL_CAP, STEP_CREATES, STEP_VERTS, false);
    }

    /**
     * The Direct path's ledger (round 7c): models are made any frame (each is its own small upload, at most
     * {@link #DIRECT_FRAME_VERTS} a frame), dropped as soon as they are superseded or expire, evicted at
     * {@link #DIRECT_CAP}.
     */
    public static ModelLedger direct() {
        return new ModelLedger(1, 1, DIRECT_CAP, DIRECT_FRAME_CREATES, DIRECT_FRAME_VERTS, true);
    }

    private ModelLedger(int every, int busyEvery, int cap, int stepCreates, int stepVerts, boolean eager) {
        this.every = every;
        this.busyEvery = busyEvery;
        this.limit = cap;
        this.stepCreates = stepCreates;
        this.stepVerts = stepVerts;
        this.eager = eager;
        byKey.defaultReturnValue(-1);
    }

    /** The most vertices this ledger keeps. */
    public int cap() {
        return limit;
    }

    /**
     * Start of a frame: whether it is a step frame, and on a step which models go (read with {@link #doomed(int)} after
     * {@link #end()}): the superseded and expired ones, then for room the least recently used idle ones.
     */
    public void begin(int frameNo) {
        frame = frameNo;
        waitingLast = waiting;
        waitingVertsLast = waitingVerts;
        waiting = waitingVerts = 0;
        made = dropped = evicted = rewritten = 0;
        nDoomed = 0;
        int gap = waitingLast > BUSY ? busyEvery : every;
        boolean adds = waitingLast > 0 && frame - lastStep >= gap;
        boolean scan = eager && frame - lastScan >= STEP_FRAMES;
        step = adds || eager && (nDead > 0 || scan);
        if (!step) return;
        if (adds) lastStep = frame;
        int kept = poolVerts;
        if (adds || scan || nDead > 0) {
            if (scan || adds) lastScan = frame;
            for (int h = 0; h < top; h++) {
                if (live[h] && (dead[h] || (adds || scan) && frame - lastUsed[h] > GRACE)) {
                    doom(h);
                    kept -= verts[h];
                }
            }
        }
        if (!adds) {
            createsLeft = vertsLeft = 0;
            return;
        }
        int need = Math.min(waitingVertsLast, stepVerts);
        // Past the cap with many waiting (more bodies in view than the pool holds, e.g. 2000 while turning), drawing them
        // all on the CPU costs more each frame than a rewrite: then any model not drawn last frame may go.
        int idle = waitingLast > BUSY ? 2 : IDLE;
        for (int e = 0; e < STEP_EVICT && kept + need > limit; e++) {
            int best = -1;
            for (int h = 0; h < top; h++) {
                if (!live[h] || isDoomedF[h] || frame - lastUsed[h] < idle) continue;
                if (best < 0 || lastUsed[h] < lastUsed[best]) best = h;
            }
            if (best < 0) break;
            doom(best);
            kept -= verts[best];
            evicted++;
        }
        createsLeft = stepCreates;
        vertsLeft = Math.max(0, Math.min(stepVerts, limit - kept));
    }

    private int nDead;

    /** Whether this is a step frame (models may be made and dropped). */
    public boolean stepping() {
        return step;
    }

    /**
     * The model of {@code agentId} at {@code tier} ({@link #modelTier}: one slot for its own mesh, one for FAR) made of
     * {@code meshes} (BodyEmitter.meshes: compared by identity, so a body whose full bake came in keeps its far model,
     * which shares its meshes) from {@code b}:
     * its handle, or -1 when it isn't there and can't be made this frame (the body waits on the CPU path). A handle whose
     * {@link #payload} is null was made just now. Another body at the same key supersedes the old model (it goes at
     * the next step; the backend hides its instances meanwhile).
     */
    public int use(int agentId, int tier, Object meshes, BakedBody b, int nVerts) {
        long k = (long) agentId << 1 | (tier == com.jams.relicforge.core.crowd.Governor.FAR ? 1 : 0);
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
            waitingVerts += nVerts;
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

    public int verts(int h) {
        return verts[h];
    }

    public int lastUsed(int h) {
        return lastUsed[h];
    }

    /**
     * End of a frame: how many models go this frame (read with {@link #doomed(int)}, then released with
     * {@link #release()}). A frame that made or dropped a model is a step (the pool is rewritten).
     */
    public int end() {
        if (!step) return 0;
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
        // Gone for this frame's bodies too: one drawn this frame asks for a new model (or waits) instead.
        if (!dead[h] && byKey.get(key[h]) == h) byKey.remove(key[h]);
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
