package com.jams.relicforge.core.horde;

import java.util.Arrays;
import java.util.function.IntConsumer;

/**
 * A spatial hash of the agents by block column, rebuilt each tick with a counting sort (no allocation once warm).
 * Serves personal space, shots and area powers: a query only looks at the cells it covers.
 */
final class AgentHash {
    private int[] start = new int[1024], order = new int[256], cellOf = new int[256], cx = new int[256], cz = new int[256];
    private int mask = 1023;

    static long cellKey(int bx, int bz) {
        return (long) bx << 32 | (bz & 0xffffffffL);
    }

    private int slot(int bx, int bz) {
        int h = bx * 0x9E3779B1 ^ bz * 0x85EBCA77;
        return (h ^ h >>> 15) & mask;
    }

    void build(Horde a) {
        int n = a.size;
        int want = Integer.highestOneBit(Math.max(1024, n * 2) - 1) << 1;
        if (want != start.length - 1 && want > start.length - 1) { start = new int[want + 1]; mask = want - 1; }
        if (order.length < n) { order = new int[n * 2]; cellOf = new int[n * 2]; cx = new int[n * 2]; cz = new int[n * 2]; }
        Arrays.fill(start, 0);
        for (int i = 0; i < n; i++) {
            int bx = (int) Math.floor(a.x[i]), bz = (int) Math.floor(a.z[i]);
            cx[i] = bx;
            cz[i] = bz;
            int s = slot(bx, bz);
            cellOf[i] = s;
            start[s + 1]++;
        }
        for (int s = 0; s < mask + 1; s++) start[s + 1] += start[s];
        int[] fill = scratch(mask + 1);
        System.arraycopy(start, 0, fill, 0, mask + 1);
        for (int i = 0; i < n; i++) order[fill[cellOf[i]]++] = i;
    }

    private int[] fillScratch = new int[0];

    private int[] scratch(int n) {
        if (fillScratch.length < n) fillScratch = new int[n];
        return fillScratch;
    }

    /** Agents in the cells round a point (callers filter by real distance; hash slots can share). */
    void query(Horde a, double px, double pz, double r, IntConsumer out) {
        int x0 = (int) Math.floor(px - r), x1 = (int) Math.floor(px + r);
        int z0 = (int) Math.floor(pz - r), z1 = (int) Math.floor(pz + r);
        if ((x1 - x0 + 1) * (z1 - z0 + 1) > mask + 1) {
            for (int i = 0; i < a.size; i++) out.accept(i);
            return;
        }
        for (int bx = x0; bx <= x1; bx++)
            for (int bz = z0; bz <= z1; bz++) {
                int s = slot(bx, bz);
                for (int k = start[s]; k < start[s + 1]; k++) {
                    int i = order[k];
                    if ((int) Math.floor(a.x[i]) == bx && (int) Math.floor(a.z[i]) == bz) out.accept(i);
                }
            }
    }

    /**
     * Indices of agents in the cells round a point (callers filter by real distance) into {@code out}; returns how many
     * (at most out.length). No allocation: the combat pass calls it every tick.
     */
    int collect(Horde a, double px, double pz, double r, int[] out) {
        int x0 = (int) Math.floor(px - r), x1 = (int) Math.floor(px + r);
        int z0 = (int) Math.floor(pz - r), z1 = (int) Math.floor(pz + r);
        int n = 0;
        for (int bx = x0; bx <= x1; bx++)
            for (int bz = z0; bz <= z1; bz++) {
                int s = slot(bx, bz);
                for (int k = start[s]; k < start[s + 1]; k++) {
                    int i = order[k];
                    if ((int) Math.floor(a.x[i]) != bx || (int) Math.floor(a.z[i]) != bz) continue;
                    if (n == out.length) return n;
                    out[n++] = i;
                }
            }
        return n;
    }

    /**
     * As {@link #collect}, but by the column each agent stood in when the hash was built, not where it is now: an agent
     * moved since (the spacing passes) is still found, near where it was. For the hard spacing (R7 B1), many a tick.
     */
    int near(double px, double pz, double r, int[] out) {
        int x0 = floor(px - r), x1 = floor(px + r);
        int z0 = floor(pz - r), z1 = floor(pz + r);
        int n = 0;
        for (int bx = x0; bx <= x1; bx++)
            for (int bz = z0; bz <= z1; bz++) {
                int s = slot(bx, bz);
                for (int k = start[s], e = start[s + 1]; k < e; k++) {
                    int i = order[k];
                    if (cx[i] != bx || cz[i] != bz) continue;
                    if (n == out.length) return n;
                    out[n++] = i;
                }
            }
        return n;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /** Agents in the 3x3 cells round agent i, not i itself. */
    void neighbours(Horde a, int i, IntConsumer out) {
        int bx = (int) Math.floor(a.x[i]), bz = (int) Math.floor(a.z[i]);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                int s = slot(bx + dx, bz + dz);
                for (int k = start[s]; k < start[s + 1]; k++) {
                    int j = order[k];
                    if (j != i) out.accept(j);
                }
            }
    }
}
