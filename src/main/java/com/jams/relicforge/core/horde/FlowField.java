package com.jams.relicforge.core.horde;

import java.util.Arrays;

/**
 * One distance field for the whole flow tier (brief B: "no per-agent path searches"): a multi-source Dijkstra
 * (Dial's bucket queue, integer costs in tenths of a block) from every target outward across the {@link NavWorld},
 * over <em>reverse</em> links so one-way drops are planned the right way round. Each agent then just walks downhill.
 *
 * <p>Built in slices under a node budget into a back buffer while agents read the front one, then swapped, so a
 * rebuild never costs a tick spike. Targets carry a starting cost: a player is 0, a far noise a head start's worth
 * more, so the nearest-or-loudest wins per agent with no extra bookkeeping.
 */
public final class FlowField {
    public static final int ORTHO = 10, DIAG = 14, STEP_UP = 4, CLIMB_PER_BLOCK = 30;
    /** Extra cost of a node beside a wall, so streams keep to the middle of a street instead of hugging walls. */
    public static final int EDGE = 5;
    static final int UNKNOWN = Integer.MAX_VALUE;
    private static final int BUCKETS = 256; // > largest edge cost (10 + 30 * MAX_CLIMB)

    private final NavWorld nav;
    // Per nav slot: front and back distance arrays, the run that wrote each node, and the chunk version they're for.
    private int[][] distF = new int[0][], stampF = new int[0][], distB = new int[0][], stampB = new int[0][];
    private int[] verF = new int[0], verB = new int[0], backRun = new int[0];
    private int runF = 0, runB = 0;
    private int maxCost;
    private boolean running;
    // Bucket queue.
    private final int[][] bucket = new int[BUCKETS][];
    private final int[] bucketN = new int[BUCKETS];
    private int cur, queued;
    /** Nodes settled by the last finished build, and expansions done in total (benchmark readouts). */
    public int lastSettled, settling;
    public long expansions;

    public FlowField(NavWorld nav) {
        this.nav = nav;
        for (int i = 0; i < BUCKETS; i++) bucket[i] = new int[64];
    }

    public boolean running() {
        return running;
    }

    /**
     * Starts a new build. {@code handles[i]} gets starting cost {@code start[i]} (tenths of a block); the field stops
     * spreading past {@code maxCost}.
     */
    public void start(int[] handles, int[] start, int n, int maxCost) {
        this.maxCost = maxCost;
        runB++;
        Arrays.fill(bucketN, 0);
        cur = 0;
        queued = 0;
        settling = 0;
        running = true;
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) min = Math.min(min, start[i]);
        for (int i = 0; i < n; i++) {
            int h = handles[i];
            if (h < 0) continue;
            int c = start[i] - (min == Integer.MAX_VALUE ? 0 : min);
            if (c >= BUCKETS) continue; // starting cost beyond one bucket ring: such a weak source never matters
            if (relax(h, start[i])) push(h, start[i]);
        }
        cur = min == Integer.MAX_VALUE ? 0 : min;
    }

    private void ensureBack(int slot) {
        if (slot >= distB.length) {
            int n = Math.max(slot + 1, distB.length * 2);
            distB = Arrays.copyOf(distB, n); stampB = Arrays.copyOf(stampB, n); verB = Arrays.copyOf(verB, n);
            distF = Arrays.copyOf(distF, n); stampF = Arrays.copyOf(stampF, n); verF = Arrays.copyOf(verF, n);
            backRun = Arrays.copyOf(backRun, n);
        }
        NavChunk c = nav.slots[slot];
        if (distB[slot] == null || distB[slot].length != c.nodes() || verB[slot] != c.version) {
            if (distB[slot] == null || distB[slot].length != c.nodes()) {
                distB[slot] = new int[c.nodes()];
                stampB[slot] = new int[c.nodes()];
            } else {
                Arrays.fill(stampB[slot], 0);
            }
            verB[slot] = c.version;
        }
    }

    /**
     * Readies a slot's back arrays for this run. A build runs over many ticks while the nav keeps changing under it (a
     * chunk rebuilt after a block edit, a slot freed and reused by another chunk), so the slot's version is checked
     * every time: a changed chunk starts over in this run with fresh arrays (its old queue entries then read as stale).
     */
    private void touch(int s) {
        if (s < backRun.length && backRun[s] == runB) {
            NavChunk c = nav.slots[s];
            if (c == null || (verB[s] == c.version && distB[s].length == c.nodes())) return;
        }
        ensureBack(s);
        backRun[s] = runB;
    }

    private int distBack(int h) {
        int s = h >>> NavWorld.IDX_BITS, i = h & NavWorld.IDX_MASK;
        touch(s);
        if (i >= stampB[s].length) return UNKNOWN; // a node of the chunk as it was before a rebuild
        return stampB[s][i] == runB ? distB[s][i] : UNKNOWN;
    }

    private boolean relax(int h, int d) {
        int s = h >>> NavWorld.IDX_BITS, i = h & NavWorld.IDX_MASK;
        touch(s);
        if (i >= stampB[s].length) return false;
        if (stampB[s][i] == runB && distB[s][i] <= d) return false;
        stampB[s][i] = runB;
        distB[s][i] = d;
        return true;
    }

    private void push(int h, int d) {
        int b = d % BUCKETS;
        if (bucketN[b] == bucket[b].length) bucket[b] = Arrays.copyOf(bucket[b], bucket[b].length * 2);
        bucket[b][bucketN[b]++] = h;
        queued++;
    }

    /** Settles up to {@code budget} nodes; returns true once the build is done and swapped in. */
    public boolean run(int budget) {
        if (!running) return true;
        while (budget > 0) {
            if (queued == 0) { finish(); return true; }
            int b = cur % BUCKETS;
            if (bucketN[b] == 0) { cur++; if (cur > maxCost) { finish(); return true; } continue; }
            int h = bucket[b][--bucketN[b]];
            queued--;
            NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
            if (c == null) continue;
            if (distBack(h) != cur) continue; // stale queue entry
            budget--;
            settling++;
            expandInto(c, h & NavWorld.IDX_MASK, cur);
        }
        return false;
    }

    /** Chunk-offset (-1..1, -1..1) to NavWorld direction index, -1 for (0,0). */
    private static final int[] CDIR = new int[9];
    static {
        Arrays.fill(CDIR, -1);
        for (int d = 0; d < 8; d++) CDIR[(NavWorld.DX[d] + 1) * 3 + NavWorld.DZ[d] + 1] = d;
    }

    /** Relaxes every node that has a link INTO node i of chunk c (reverse edges). */
    private void expandInto(NavChunk c, int i, int d) {
        int target = c.slot << NavWorld.IDX_BITS | i;
        int col = c.col[i];
        int lx = col & 15, lz = col >> 4;
        int edgeCost = c.edge[i] != 0 ? EDGE : 0; // entering this node from A
        for (int dir = 0; dir < 8; dir++) {
            int ax = lx + NavWorld.DX[dir], az = lz + NavWorld.DZ[dir];
            NavChunk ac = c;
            if (ax < 0 || ax > 15 || az < 0 || az > 15) {
                ac = c.nb[CDIR[((ax >> 4) + 1) * 3 + (az >> 4) + 1]];
                if (ac == null) continue;
                ax &= 15;
                az &= 15;
            }
            int acol = az << 4 | ax;
            int back = (dir + 4) & 7; // A's direction toward us
            int[] links = ac.linkNode;
            for (int a = ac.colStart[acol], end = ac.colStart[acol + 1]; a < end; a++) {
                if (links[a * 8 + back] != target) continue;
                int nd = d + cost(ac.linkDy[a * 8 + back], back) + edgeCost;
                expansions++;
                if (nd > maxCost) continue;
                int ah = ac.slot << NavWorld.IDX_BITS | a;
                if (relax(ah, nd)) push(ah, nd);
            }
        }
    }

    static int cost(int dy, int dir) {
        int base = (dir & 1) == 0 ? ORTHO : DIAG;
        if (dy >= 2) return base + CLIMB_PER_BLOCK * dy;
        if (dy == 1) return base + STEP_UP;
        if (dy < 0) return base + Math.min(-dy, 12);
        return base;
    }

    private void finish() {
        running = false;
        lastSettled = settling;
        int[][] t = distF; distF = distB; distB = t;
        t = stampF; stampF = stampB; stampB = t;
        int[] v = verF; verF = verB; verB = v;
        int r = runF; runF = runB; runB = r;
        // The back buffer's stamps were from an older run; make sure the next run's ids never collide with them.
        runB = Math.max(runB, runF);
    }

    /** Distance (tenths of a block) of a node in the live field, or {@link #UNKNOWN}. */
    public int dist(int h) {
        if (h < 0) return UNKNOWN;
        int s = h >>> NavWorld.IDX_BITS, i = h & NavWorld.IDX_MASK;
        if (s >= distF.length || distF[s] == null) return UNKNOWN;
        NavChunk c = nav.slots[s];
        if (c == null || verF[s] != c.version || i >= distF[s].length) return UNKNOWN;
        return stampF[s][i] == runF ? distF[s][i] : UNKNOWN;
    }

    /** Works on the build for about {@code nanos}; true once done and swapped in. */
    public boolean runFor(long nanos) {
        long end = System.nanoTime() + nanos;
        while (running) {
            if (run(1024)) return true;
            if (System.nanoTime() >= end) return false;
        }
        return true;
    }

    /** Builds the whole field at once (tests, offline sim warm-up). */
    public void buildNow(int[] handles, int[] start, int n, int maxCost) {
        start(handles, start, n, maxCost);
        while (!run(1 << 20)) { }
    }
}
