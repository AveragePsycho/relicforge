package com.jams.relicforge.core.horde;

/**
 * Which crowd bodies get a hit proxy (horde rework W4): per player, the nearest {@link HordeTuning#proxyCap} bodies
 * within {@link HordeTuning#proxyRadius} want one; a body keeps the one it has until it is past
 * {@link HordeTuning#proxyKeep} of every player or its rank among a player's nearest passes
 * {@link HordeTuning#proxyKeepRank} (hysteresis, so bodies jostling at the edge don't trade proxies every pass).
 * The total never passes {@code proxyCap} x players or {@link HordeTuning#proxyGlobalCap}.
 *
 * <p>One {@link #pass} answers two lists: {@link #release} (ids whose proxy goes back to the pool) and {@link #assign}
 * (ids that get one, nearest first, already cut to the room left). Pure, no Minecraft, and no allocation once its
 * scratch has grown to the crowd's size.
 */
public final class ProxyAssign {
    /** Ids whose proxy is let go this pass. */
    public int[] release = new int[64];
    public int releaseN;
    /** Ids that get a proxy this pass, nearest first. */
    public int[] assign = new int[64];
    public int assignN;

    private long[] near = new long[4 * 64];
    private int[] nearN = new int[4];
    private byte[] mark = new byte[256];
    private float[] bestD = new float[256];
    private long[] cand = new long[64];
    private static final byte KEEP = 1, WANT = 2;

    /**
     * One pass. {@code xyz}: the players' feet (3 a player); {@code inUse}: proxies the host has out now (all of them
     * held by bodies marked {@link Horde#proxied}).
     */
    public void pass(Horde h, int players, double[] xyz, HordeTuning t, int inUse) {
        releaseN = 0;
        assignN = 0;
        int n = h.size();
        if (mark.length < n) { mark = new byte[n * 2]; bestD = new float[n * 2]; }
        for (int i = 0; i < n; i++) mark[i] = 0;
        int keepRank = Math.max(t.proxyCap, t.proxyKeepRank);
        double keepR = t.proxyKeep, wantR = t.proxyRadius, keep2 = keepR * keepR;
        if (nearN.length < players) { nearN = new int[players * 2]; near = new long[players * 2 * keepRank]; }
        if (near.length < players * keepRank) near = new long[players * keepRank];
        for (int p = 0; p < players; p++) nearN[p] = 0;
        // One walk over the crowd: each body against each player (cheaper than a hash query over 57 x 57 blocks a
        // player), kept in that player's nearest keepRank (sorted ascending, insertion).
        for (int i = 0; i < n; i++) {
            float x = h.x[i], y = h.y[i], z = h.z[i];
            for (int p = 0; p < players; p++) {
                double dx = x - xyz[p * 3], dz = z - xyz[p * 3 + 2];
                double d2 = dx * dx + dz * dz;
                if (d2 > keep2) continue;
                double dy = y - xyz[p * 3 + 1];
                d2 += dy * dy;
                if (d2 > keep2) continue;
                long key = (long) (d2 * 256) << 32 | i;
                int base = p * keepRank, b = nearN[p];
                if (b == keepRank && key >= near[base + b - 1]) continue;
                int at = b < keepRank ? b++ : b - 1;
                while (at > 0 && near[base + at - 1] > key) { near[base + at] = near[base + at - 1]; at--; }
                near[base + at] = key;
                nearN[p] = b;
            }
        }
        for (int p = 0; p < players; p++) {
            int base = p * keepRank;
            for (int r = 0; r < nearN[p]; r++) {
                int i = (int) near[base + r];
                float d2 = (float) ((near[base + r] >>> 32) / 256.0);
                if (mark[i] == 0 || d2 < bestD[i]) bestD[i] = d2;
                mark[i] |= KEEP;
                if (r < t.proxyCap && d2 <= wantR * wantR) mark[i] |= WANT;
            }
        }
        int c = 0;
        for (int i = 0; i < n; i++) {
            if (h.proxied[i]) {
                if ((mark[i] & KEEP) == 0) {
                    if (releaseN == release.length) release = java.util.Arrays.copyOf(release, releaseN * 2);
                    release[releaseN++] = h.id[i];
                }
            } else if ((mark[i] & WANT) != 0) {
                if (c == cand.length) cand = java.util.Arrays.copyOf(cand, c * 2);
                cand[c++] = (long) (bestD[i] * 256) << 32 | h.id[i];
            }
        }
        int room = Math.min(t.proxyCap * players, t.proxyGlobalCap) - (inUse - releaseN);
        if (room <= 0 || c == 0) return;
        // Nearest first (insertion sort: a pass rarely has more than a few new ones).
        for (int k = 1; k < c; k++) {
            long v = cand[k];
            int j = k - 1;
            while (j >= 0 && cand[j] > v) { cand[j + 1] = cand[j]; j--; }
            cand[j + 1] = v;
        }
        int take = Math.min(room, c);
        if (assign.length < take) assign = new int[take * 2];
        for (int k = 0; k < take; k++) assign[k] = (int) cand[k];
        assignN = take;
    }
}
