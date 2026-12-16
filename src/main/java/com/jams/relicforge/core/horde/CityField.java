package com.jams.relicforge.core.horde;

import java.util.Arrays;

/**
 * The far tier (brief B, "city field"): a population count per city cell ({@link #CELL} blocks square), no entities.
 * Counts drift between neighbouring cells on a slow tick (more at night) and are drawn toward noise. Every move is a
 * whole agent, so the total is exact: what the flow tier takes out comes back when it folds in.
 */
public final class CityField {
    public static final int CELL = 32;

    private final LongIntMap index = new LongIntMap(64);
    private long[] keys = new long[64];
    private int[] count = new int[64];
    private float[] heat = new float[64], carry = new float[64], shelter = new float[64], regrow = new float[64];
    /** The count each cell settles back to while the outbreak is active (0: none; the yard sets none). */
    private int[] base = new int[64];
    private int n;
    /** withinReach answers per (cell, reach in cells), forgotten when a cell is added. */
    private LongIntMap reach = new LongIntMap(256);

    public static long key(int cellX, int cellZ) {
        return (long) cellX << 32 | (cellZ & 0xffffffffL);
    }

    public static long keyAt(double x, double z) {
        return key(Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL));
    }

    public static int cellX(long k) { return (int) (k >> 32); }

    public static int cellZ(long k) { return (int) k; }

    /** Makes a cell part of the city (it can hold and pass on population); shelter 0..1 = how much it holds by day. */
    public void addCell(int cx, int cz, float shelterShare) {
        long k = key(cx, cz);
        int i = index.get(k);
        if (i < 0) {
            if (n == keys.length) grow();
            i = n++;
            keys[i] = k;
            index.put(k, i);
            reach = new LongIntMap(256);
        }
        shelter[i] = shelterShare;
    }

    public boolean isCity(long k) { return index.get(k) >= 0; }

    /** Sets the count a cell grows back to ({@link #regrow}). */
    public void setBase(long k, int b) {
        int i = index.get(k);
        if (i >= 0) base[i] = Math.max(0, b);
    }

    public int base(long k) {
        int i = index.get(k);
        return i < 0 ? 0 : base[i];
    }

    /**
     * Whether (x,z) is within {@code blocks} of a city cell (pursuit: a hunt gives up past the city's reach). Answers
     * are kept per cell, so a crowd asking every second costs a map read each.
     */
    public boolean withinReach(double x, double z, double blocks) {
        int cx = Math.floorDiv((int) Math.floor(x), CELL), cz = Math.floorDiv((int) Math.floor(z), CELL);
        int r = (int) Math.ceil(blocks / CELL);
        long ck = key(cx, cz) * 31 + r;
        int v = reach.get(ck);
        if (v >= 0) return v == 1;
        boolean found = false;
        for (int dx = -r; dx <= r && !found; dx++)
            for (int dz = -r; dz <= r && !found; dz++)
                if (dx * dx + dz * dz <= r * r && index.get(key(cx + dx, cz + dz)) >= 0) found = true;
        reach.put(ck, found ? 1 : 0);
        return found;
    }

    /**
     * Growth back toward each cell's base (the outbreak regrows a cleared street over days, never forever empty):
     * {@code share} of a cell's base comes back per call, scaled by {@code weight} for the cell (deeper cells faster);
     * cells {@code skip} rejects (a player is near) grow nothing. Returns how many came back.
     */
    public int regrow(double share, java.util.function.LongToDoubleFunction weight, java.util.function.LongPredicate skip) {
        int grown = 0;
        for (int i = 0; i < n; i++) {
            if (count[i] >= base[i] || skip.test(keys[i])) continue;
            regrow[i] += (float) (base[i] * share * weight.applyAsDouble(keys[i]));
            int g = Math.min((int) regrow[i], base[i] - count[i]);
            if (g <= 0) continue;
            regrow[i] -= g;
            count[i] += g;
            grown += g;
        }
        return grown;
    }

    public int cells() { return n; }

    public long keyOf(int i) { return keys[i]; }

    public int count(long k) {
        int i = index.get(k);
        return i < 0 ? 0 : count[i];
    }

    public int countAt(int i) { return count[i]; }

    public float heatAt(int i) { return heat[i]; }

    /** Puts agents into a cell (a fold, a demotion, regrowth). Off-city positions go to the nearest city cell. */
    public void add(long k, int amount) {
        int i = index.get(k);
        if (i < 0) i = nearest(k);
        if (i < 0) return;
        count[i] += amount;
    }

    /** Takes up to {@code amount} from a cell; returns how many it gave. */
    public int take(long k, int amount) {
        int i = index.get(k);
        if (i < 0) return 0;
        int t = Math.min(amount, count[i]);
        count[i] -= t;
        return t;
    }

    public long total() {
        long t = 0;
        for (int i = 0; i < n; i++) t += count[i];
        return t;
    }

    /** A noise at (x,z): heats cells within radius, drawing their crowds toward it over the next slow ticks. */
    public void noise(double x, double z, double radius, float strength) {
        int r = (int) Math.ceil(radius / CELL);
        int ccx = Math.floorDiv((int) x, CELL), ccz = Math.floorDiv((int) z, CELL);
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                int i = index.get(key(ccx + dx, ccz + dz));
                if (i < 0) continue;
                double d = Math.hypot(dx, dz) * CELL;
                if (d > radius) continue;
                heat[i] = Math.max(heat[i], (float) (strength * (1 - d / radius)));
            }
    }

    /**
     * One slow step (the game runs it every few seconds). {@code night} 0..1. Each cell sends a share of its crowd to
     * its city neighbours, more toward hotter (noisier) ones and, by day, toward sheltered ones; heat fades.
     */
    public void drift(double night, java.util.Random r) {
        int[] delta = new int[n];
        for (int i = 0; i < n; i++) {
            if (count[i] == 0) continue;
            double share = 0.01 + 0.05 * night + 0.1 * heatGradientOut(i);
            carry[i] += (float) (count[i] * share);
            int moving = (int) carry[i];
            if (moving == 0) continue;
            carry[i] -= moving;
            int cx = cellX(keys[i]), cz = cellZ(keys[i]);
            int[] nb = new int[4];
            double[] w = new double[4];
            double sum = 0;
            for (int d = 0; d < 4; d++) {
                int j = index.get(key(cx + NavWorld.DX[d * 2], cz + NavWorld.DZ[d * 2]));
                nb[d] = j;
                if (j < 0) continue;
                w[d] = 1 + 6 * Math.max(0, heat[j] - heat[i]) + (1 - night) * 2 * shelter[j];
                sum += w[d];
            }
            if (sum == 0) continue;
            for (int m = 0; m < moving && count[i] + delta[i] > 0; m++) {
                double pick = r.nextDouble() * sum;
                for (int d = 0; d < 4; d++) {
                    if (nb[d] < 0) continue;
                    pick -= w[d];
                    if (pick <= 0) { delta[i]--; delta[nb[d]]++; break; }
                }
            }
        }
        for (int i = 0; i < n; i++) {
            count[i] += delta[i];
            heat[i] *= 0.85f;
            if (heat[i] < 0.01f) heat[i] = 0;
        }
    }

    private double heatGradientOut(int i) {
        int cx = cellX(keys[i]), cz = cellZ(keys[i]);
        double g = 0;
        for (int d = 0; d < 4; d++) {
            int j = index.get(key(cx + NavWorld.DX[d * 2], cz + NavWorld.DZ[d * 2]));
            if (j >= 0) g = Math.max(g, heat[j] - heat[i]);
        }
        return Math.min(1, g);
    }

    private int nearest(long k) {
        int cx = cellX(k), cz = cellZ(k), best = -1;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            long dx = cellX(keys[i]) - cx, dz = cellZ(keys[i]) - cz, d = dx * dx + dz * dz;
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    private void grow() {
        int m = keys.length * 2;
        keys = Arrays.copyOf(keys, m); count = Arrays.copyOf(count, m); heat = Arrays.copyOf(heat, m);
        carry = Arrays.copyOf(carry, m); shelter = Arrays.copyOf(shelter, m);
        regrow = Arrays.copyOf(regrow, m); base = Arrays.copyOf(base, m);
    }

    // ---------------------------------------------------------------- saving (the game stores these in SavedData)

    public long[] saveKeys() { return Arrays.copyOf(keys, n); }

    public int[] saveCounts() { return Arrays.copyOf(count, n); }

    public float[] saveShelter() { return Arrays.copyOf(shelter, n); }

    public int[] saveBase() { return Arrays.copyOf(base, n); }

    public void load(long[] k, int[] c, float[] s) {
        load(k, c, s, null);
    }

    public void load(long[] k, int[] c, float[] s, int[] b) {
        for (int i = 0; i < k.length; i++) {
            addCell(cellX(k[i]), cellZ(k[i]), s == null ? 0 : s[i]);
            int j = index.get(k[i]);
            count[j] = c[i];
            if (b != null && i < b.length) base[j] = b[i];
        }
    }
}
