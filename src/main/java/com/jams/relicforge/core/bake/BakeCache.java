package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Baked Bloomed bodies by seed, least recently used dropped first (horde rework W1). Bakes run on a worker the caller
 * gives {@link #pump}; the owning thread (the render thread) never waits for one: {@link #getOrQueue} answers null
 * until the bake is in, and the renderer draws {@link BakedBody#farOnly} meanwhile.
 *
 * <p>Owner-thread only: {@link #getOrQueue}, {@link #needFull}, {@link #pump}, {@link #pending}, {@link #size}. Workers
 * only bake and hand results back through a queue the next pump takes in. Lookups allocate nothing.
 *
 * <p>A bake is genome, assembly, parts, mid and far meshes, rig and clips; the full meshes (a hero's) are a second
 * job, run only once {@link #needFull} asks for them.
 */
public final class BakeCache {
    private static final byte EMPTY = 0, QUEUED = 1, BAKING = 2, READY = 3, FAILED = 4;

    private final BodyPool pool;
    private final int capacity, maxInFlight;
    private final long[] key;
    private final BakedBody[] body;
    private final byte[] state;
    private final boolean[] wantFull, fullBusy;
    private final int[] prev, next;
    private int head = -1, tail = -1, used;
    /** Open-addressed seed table: node index or -1. */
    private final int[] table;
    private final int mask;
    /** Nodes waiting to bake (ring of node indices with their seeds, to skip any evicted since). */
    private final int[] queueNode, fullNode;
    private final long[] queueSeed, fullSeed;
    private int qHead, qSize, fHead, fSize;
    private int inFlight;
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();

    private record Done(long seed, BakedBody body, boolean full, Throwable error) {}

    public BakeCache(int capacity, BodyPool pool) {
        this(capacity, pool, 2);
    }

    /** @param maxInFlight bakes running at once (each is a fraction of a millisecond of one worker) */
    public BakeCache(int capacity, BodyPool pool, int maxInFlight) {
        this.pool = pool;
        this.capacity = Math.max(1, capacity);
        this.maxInFlight = Math.max(1, maxInFlight);
        key = new long[this.capacity];
        body = new BakedBody[this.capacity];
        state = new byte[this.capacity];
        wantFull = new boolean[this.capacity];
        fullBusy = new boolean[this.capacity];
        prev = new int[this.capacity];
        next = new int[this.capacity];
        int size = Integer.highestOneBit(this.capacity * 2 - 1) << 1;
        table = new int[size];
        java.util.Arrays.fill(table, -1);
        mask = size - 1;
        queueNode = new int[this.capacity];
        queueSeed = new long[this.capacity];
        fullNode = new int[this.capacity];
        fullSeed = new long[this.capacity];
    }

    /** The baked body for a seed, or null while it bakes (queued now if it wasn't). Never blocks. */
    public BakedBody getOrQueue(long seed) {
        int n = find(seed);
        if (n >= 0) {
            touch(n);
            return state[n] == READY ? body[n] : null;
        }
        n = insert(seed);
        if (n < 0) return null;
        state[n] = QUEUED;
        if (qSize < capacity) {
            int at = (qHead + qSize) % capacity;
            queueNode[at] = n;
            queueSeed[at] = seed;
            qSize++;
        }
        return null;
    }

    /** Asks for a seed's full meshes (a hero candidate); they arrive on a later pump. */
    public void needFull(long seed) {
        int n = find(seed);
        if (n < 0 || wantFull[n]) return;
        wantFull[n] = true;
        if (state[n] == READY) queueFull(n, seed);
    }

    private void queueFull(int n, long seed) {
        if (body[n].hasFull() || fullBusy[n] || fSize >= capacity) return;
        int at = (fHead + fSize) % capacity;
        fullNode[at] = n;
        fullSeed[at] = seed;
        fSize++;
    }

    /** Takes in finished bakes and starts queued ones (at most maxInFlight running) on {@code worker}. */
    public void pump(Executor worker) {
        Done d;
        while ((d = done.poll()) != null) {
            inFlight--;
            int n = find(d.seed());
            if (n < 0) continue;   // dropped while it baked
            if (d.full()) {
                fullBusy[n] = false;
                if (d.body() != null) body[n] = d.body();
                continue;
            }
            if (d.error() != null) {
                state[n] = FAILED;
                BodyBaker.warn.accept("Relicforge: baking a Bloomed body failed: " + d.error());
                continue;
            }
            body[n] = d.body();
            state[n] = READY;
            if (wantFull[n]) queueFull(n, d.seed());
        }
        while (inFlight < maxInFlight && fSize > 0) {
            int n = fullNode[fHead];
            long seed = fullSeed[fHead];
            fHead = (fHead + 1) % capacity;
            fSize--;
            if (key[n] != seed || state[n] != READY || body[n].hasFull() || fullBusy[n]) continue;
            fullBusy[n] = true;
            inFlight++;
            BakedBody b = body[n];
            worker.execute(() -> {
                BakedBody out = null;
                try {
                    out = BodyBaker.withFull(b, BloomBodies.genome(seed));
                } catch (RuntimeException ignored) {
                    // Left without full meshes: the renderer keeps the mid ones.
                }
                done.add(new Done(seed, out, true, null));
            });
        }
        while (inFlight < maxInFlight && qSize > 0) {
            int n = queueNode[qHead];
            long seed = queueSeed[qHead];
            qHead = (qHead + 1) % capacity;
            qSize--;
            if (key[n] != seed || state[n] != QUEUED) continue;
            state[n] = BAKING;
            inFlight++;
            boolean full = wantFull[n];
            worker.execute(() -> {
                try {
                    done.add(new Done(seed, bake(pool, seed, full), false, null));
                } catch (RuntimeException e) {
                    done.add(new Done(seed, null, false, e));
                }
            });
        }
    }

    /** Bakes one seed now, on this thread (a worker's job; also for tools and tests). */
    public static BakedBody bake(BodyPool pool, long seed, boolean full) {
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        return BodyBaker.bake(a, g, skin, full);
    }

    /** Bakes queued or running. */
    public int pending() {
        int n = 0;
        for (int i = 0; i < used; i++) if (state[i] == QUEUED || state[i] == BAKING) n++;
        return n;
    }

    /** Seeds held (any state). */
    public int size() {
        int n = 0;
        for (int i = 0; i < used; i++) if (state[i] != EMPTY) n++;
        return n;
    }

    // ---------------------------------------------------------------------------------------------------------- table

    private static int hash(long seed) {
        long h = seed * 0x9E3779B97F4A7C15L;
        return (int) (h ^ (h >>> 32));
    }

    private int find(long seed) {
        int i = hash(seed) & mask;
        while (true) {
            int n = table[i];
            if (n < 0) return -1;
            if (key[n] == seed && state[n] != EMPTY) return n;
            i = (i + 1) & mask;
        }
    }

    /** A node for a new seed: a fresh one, or the least recently used that isn't baking. -1 if every node is busy. */
    private int insert(long seed) {
        int n;
        if (used < capacity) {
            n = used++;
        } else {
            n = tail;
            while (n >= 0 && (state[n] == BAKING || fullBusy[n])) n = prev[n];
            if (n < 0) return -1;
            remove(n);
        }
        key[n] = seed;
        body[n] = null;
        wantFull[n] = false;
        fullBusy[n] = false;
        state[n] = QUEUED;
        int i = hash(seed) & mask;
        while (table[i] >= 0) i = (i + 1) & mask;
        table[i] = n;
        prev[n] = -1;
        next[n] = head;
        if (head >= 0) prev[head] = n;
        head = n;
        if (tail < 0) tail = n;
        return n;
    }

    private void remove(int n) {
        // Unlink from the recency list.
        if (prev[n] >= 0) next[prev[n]] = next[n];
        else head = next[n];
        if (next[n] >= 0) prev[next[n]] = prev[n];
        else tail = prev[n];
        // Out of the table, shifting later entries of its run back (linear probing).
        int i = hash(key[n]) & mask;
        while (table[i] != n) i = (i + 1) & mask;
        table[i] = -1;
        int j = i;
        while (true) {
            j = (j + 1) & mask;
            int m = table[j];
            if (m < 0) break;
            int k = hash(key[m]) & mask;
            // Move m back into i if its home k isn't cyclically in (i, j].
            boolean stay = i <= j ? (i < k && k <= j) : (i < k || k <= j);
            if (!stay) {
                table[i] = m;
                table[j] = -1;
                i = j;
            }
        }
        state[n] = EMPTY;
        body[n] = null;
    }

    private void touch(int n) {
        if (head == n) return;
        next[prev[n]] = next[n];
        if (next[n] >= 0) prev[next[n]] = prev[n];
        else tail = prev[n];
        prev[n] = -1;
        next[n] = head;
        prev[head] = n;
        head = n;
    }
}
