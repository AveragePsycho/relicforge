package com.jams.relicforge.core.crowd;

/**
 * The frame governor (horde rework W2): picks each visible body's detail (FULL, MID, FAR or SKIP) so the whole crowd
 * stays under a vertex budget, nearest bodies first. Pure; preallocated; no sort (bodies are bucketed into 1-block
 * rings by a counting sort and the rings walked).
 *
 * <p>Wanted detail by distance, with 10% hysteresis on each line so a body walking along one doesn't flicker: FULL
 * within 12 blocks (at most {@link #MAX_FULL_NEAR} of them, and only with its full mesh baked), MID to 24, FAR to the
 * far line, SKIP past it. Over budget, it demotes FULL bodies farthest first to MID (never below 2 FULL while any body
 * is within 6 blocks), then MID farthest first to FAR, then the farthest FAR bodies are skipped. Under 60% of the
 * budget it promotes the nearest MID bodies that have a full mesh to FULL until 80% is used (mid meshes lose growth
 * and mould detail; small groups keep it).
 */
public final class Governor {
    public static final byte FULL = 0, MID = 1, FAR = 2, SKIP = 3, NONE = 4;
    /** FULL bodies chosen by distance (heroes); promotions with headroom may add more. */
    public static final int MAX_FULL_NEAR = 8;
    public static final float FULL_R = 12, MID_R = 24, FAR_R = 64, FAR_R_NO_CELLS = 128;
    /** Hysteresis on every line, as a share of its distance. */
    public static final float HYST = 0.1f;
    /** Rings (1 block each); everything past the last ring shares it. */
    public static final int RINGS = 130;

    // ---- inputs, per visible body k (set by the caller, then run)
    public float[] dist = new float[0];
    public int[] vFull = new int[0], vMid = new int[0], vFar = new int[0];
    public boolean[] hasFull = new boolean[0];
    /** The body's tier last frame (NONE when new or not drawn). */
    public byte[] prev = new byte[0];
    // ---- output
    public byte[] tier = new byte[0];
    /** Visible bodies near to far (indices into the arrays above), valid after run. */
    public int[] order = new int[0];

    /** Results of the last run. */
    public int used, demoted, promoted;
    public float farLine = FAR_R;
    /** Promote with headroom (off only in benches that compare a fixed amount of work). */
    public boolean promote = true;

    private final int[] ringCount = new int[RINGS + 1];

    /** Room for n bodies (grows; allocation only when the crowd outgrows the arrays). */
    public void ensure(int n) {
        if (dist.length >= n) return;
        int c = Math.max(n, dist.length * 2);
        dist = java.util.Arrays.copyOf(dist, c);
        vFull = java.util.Arrays.copyOf(vFull, c);
        vMid = java.util.Arrays.copyOf(vMid, c);
        vFar = java.util.Arrays.copyOf(vFar, c);
        hasFull = java.util.Arrays.copyOf(hasFull, c);
        prev = java.util.Arrays.copyOf(prev, c);
        tier = java.util.Arrays.copyOf(tier, c);
        order = java.util.Arrays.copyOf(order, c);
    }

    private static int verts(byte t, int full, int mid, int far) {
        return t == FULL ? full : t == MID ? mid : t == FAR ? far : 0;
    }

    /** The detail a body wants by distance alone, against its last tier. */
    public static byte wanted(float d, byte prev, float farLine) {
        if (d < line(FULL_R, FULL, prev)) return FULL;
        if (d < line(MID_R, MID, prev)) return MID;
        if (d < line(farLine, FAR, prev)) return FAR;
        return SKIP;
    }

    private static float line(float r, byte tierInside, byte prev) {
        if (prev == NONE) return r;
        return prev <= tierInside ? r * (1 + HYST) : r * (1 - HYST);
    }

    /**
     * Chooses tiers for {@code n} bodies under {@code budget} vertices. Returns the vertices planned.
     */
    public int run(int n, int budget) {
        demoted = promoted = 0;
        // Counting sort into 1-block rings.
        java.util.Arrays.fill(ringCount, 0);
        for (int k = 0; k < n; k++) ringCount[ring(dist[k]) + 1]++;
        for (int r = 1; r <= RINGS; r++) ringCount[r] += ringCount[r - 1];
        for (int k = 0; k < n; k++) order[ringCount[ring(dist[k])]++] = k;

        // Wanted tiers, nearest first.
        int u = 0, full = 0;
        boolean close = false;
        for (int i = 0; i < n; i++) {
            int k = order[i];
            byte t = wanted(dist[k], prev[k], farLine);
            if (t == FULL) {
                if (full >= MAX_FULL_NEAR || !hasFull[k]) t = MID;
                else full++;
            }
            if (dist[k] < 6) close = true;
            tier[k] = t;
            u += verts(t, vFull[k], vMid[k], vFar[k]);
        }
        // Over budget: FULL to MID, farthest first (keep 2 while a body is within 6 blocks).
        for (int i = n - 1; i >= 0 && u > budget; i--) {
            int k = order[i];
            if (tier[k] != FULL) continue;
            if (close && full <= 2) break;
            tier[k] = MID;
            full--;
            u += vMid[k] - vFull[k];
            demoted++;
        }
        // Then MID to FAR, farthest first.
        for (int i = n - 1; i >= 0 && u > budget; i--) {
            int k = order[i];
            if (tier[k] != MID) continue;
            tier[k] = FAR;
            u += vFar[k] - vMid[k];
            demoted++;
        }
        // Then the farthest FAR bodies are left out.
        for (int i = n - 1; i >= 0 && u > budget; i--) {
            int k = order[i];
            if (tier[k] != FAR) continue;
            tier[k] = SKIP;
            u -= vFar[k];
            demoted++;
        }
        // Headroom: nearest MID bodies with a full mesh up to FULL.
        if (promote && u < budget * 0.6f) {
            int cap = (int) (budget * 0.8f);
            for (int i = 0; i < n; i++) {
                int k = order[i];
                if (tier[k] != MID || !hasFull[k]) continue;
                int add = vFull[k] - vMid[k];
                if (u + add > cap) continue;
                tier[k] = FULL;
                u += add;
                promoted++;
            }
        }
        used = u;
        return u;
    }

    private static int ring(float d) {
        int r = (int) d;
        return r < 0 ? 0 : Math.min(RINGS - 1, r);
    }
}
