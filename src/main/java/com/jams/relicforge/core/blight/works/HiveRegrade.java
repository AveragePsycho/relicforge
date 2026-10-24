package com.jams.relicforge.core.blight.works;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Where a dead Hive's ground goes back to (rf539). A Hive cuts its terraces into hills, digs its Siphon's bore and its
 * conduits' trenches, and sets its floors into the ground; when it is gone the land it dug heals over. Nothing records
 * the ground it took, so the height of each column it dug is drawn from the land left round it: the ground's top on
 * the untouched columns at its edge, smoothed across the dug ones (each the mean of its four neighbours, as a soap film
 * sets across a wire loop), so a hill it cut grows back as a slope between the land on either side.
 * Pure, so it can be tested; the game measures the edge and lays the blocks.
 */
public final class HiveRegrade {
    private HiveRegrade() {}

    /** A column's key. */
    public static long column(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static int x(long column) {
        return (int) (column >> 32);
    }

    public static int z(long column) {
        return (int) column;
    }

    /** The most rounds the smoothing takes, and the change in a round under which it has settled. */
    static final int ROUNDS = 600;
    static final double SETTLED = 0.02;

    /**
     * The top of the healed ground on each dug column: {@code edge} gives the ground's top on the columns round them
     * (any column not dug and not in it, such as one whose chunk isn't loaded, is left out of the sums). Empty when
     * there is no edge to go by.
     */
    public static Map<Long, Integer> heights(Set<Long> dug, Map<Long, Integer> edge) {
        Map<Long, Integer> out = new HashMap<>();
        if (dug.isEmpty() || edge.isEmpty()) return out;
        double mean = edge.values().stream().mapToInt(Integer::intValue).average().orElse(0);
        Long[] cols = dug.toArray(new Long[0]);
        Map<Long, Integer> index = new HashMap<>();
        for (int i = 0; i < cols.length; i++) index.put(cols[i], i);
        // Each dug column's neighbours: another dug one (by index) or a fixed edge height.
        int[][] near = new int[cols.length][];
        double[][] fixed = new double[cols.length][];
        for (int i = 0; i < cols.length; i++) {
            int x = x(cols[i]), z = z(cols[i]);
            long[] ns = {column(x + 1, z), column(x - 1, z), column(x, z + 1), column(x, z - 1)};
            int[] in = new int[4];
            double[] fx = new double[4];
            int ni = 0, nf = 0;
            for (long n : ns) {
                Integer j = index.get(n);
                if (j != null) in[ni++] = j;
                else if (edge.containsKey(n)) fx[nf++] = edge.get(n);
            }
            near[i] = java.util.Arrays.copyOf(in, ni);
            fixed[i] = java.util.Arrays.copyOf(fx, nf);
        }
        double[] h = new double[cols.length];
        java.util.Arrays.fill(h, mean);
        for (int round = 0; round < ROUNDS; round++) {
            double moved = 0;
            for (int i = 0; i < cols.length; i++) {
                int count = near[i].length + fixed[i].length;
                if (count == 0) continue;
                double sum = 0;
                for (int j : near[i]) sum += h[j];
                for (double f : fixed[i]) sum += f;
                double next = sum / count;
                moved = Math.max(moved, Math.abs(next - h[i]));
                h[i] = next; // in place (Gauss-Seidel), so it settles in fewer rounds
            }
            if (moved < SETTLED) break;
        }
        for (int i = 0; i < cols.length; i++) out.put(cols[i], (int) Math.round(h[i]));
        return out;
    }

    /** What a dead Siphon's bore fills with (rf539): a seam of ore where it drew from the ground. */
    public enum Ore { ROCK, COAL, IRON, COPPER, GOLD, REDSTONE, LAPIS, DIAMOND, EMERALD, QUARTZ, ANCIENT_DEBRIS }

    private static final Ore[] OVERWORLD = {Ore.ROCK, Ore.COAL, Ore.IRON, Ore.COPPER, Ore.GOLD, Ore.REDSTONE, Ore.LAPIS, Ore.DIAMOND, Ore.EMERALD};
    private static final int[] OVERWORLD_WEIGHT = {30, 18, 18, 14, 7, 6, 4, 2, 1};
    private static final Ore[] NETHER = {Ore.ROCK, Ore.QUARTZ, Ore.GOLD, Ore.ANCIENT_DEBRIS};
    private static final int[] NETHER_WEIGHT = {30, 42, 26, 2};

    /** One block of the seam, from a roll in [0, 1): mostly ore, in a matrix of the ground's rock. */
    public static Ore ore(double roll, boolean nether) {
        Ore[] kinds = nether ? NETHER : OVERWORLD;
        int[] weights = nether ? NETHER_WEIGHT : OVERWORLD_WEIGHT;
        int total = 0;
        for (int w : weights) total += w;
        double at = roll * total;
        for (int i = 0; i < kinds.length; i++) {
            at -= weights[i];
            if (at < 0) return kinds[i];
        }
        return kinds[kinds.length - 1];
    }
}
