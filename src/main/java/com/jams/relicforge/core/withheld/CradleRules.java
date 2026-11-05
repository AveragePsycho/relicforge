package com.jams.relicforge.core.withheld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Cat's Cradle suite's numbers (Withheld Index S4, behind the Unwoven Knot): strands strung between two ends (a
 * block or a creature), walked on by the bearer's side; what's strung shares its hits; three strands or more closing a
 * loop make a figure, a net nothing inside leaves. Pure.
 */
public final class CradleRules {
    private CradleRules() {}

    /** Strands up at once by tier (Rare, Fabled, Mythic), one more standing alone. */
    public static int strands(int tierFromRare, boolean alone) {
        int[] by = {2, 6, 6};
        return by[Math.max(0, Math.min(2, tierFromRare))] + (alone ? 1 : 0);
    }

    /** Ticks a strand stays up by tier; -1 at Mythic (it stays until the bearer goes {@link #LEAVE} away). */
    public static int life(int tierFromRare) {
        return tierFromRare >= 2 ? -1 : 30 * 20;
    }

    /** How far a cradle cast reaches, the longest strand, and how far away a Mythic bearer's strands come down. */
    public static final double REACH = 24, LONGEST = 32, LEAVE = 64;
    /** How near the look must pass to a strand to pluck or cut it, and how near a strand counts as on it. */
    public static final double NEAR = 0.8;
    /** The share of a hit carried to the strand's other end. */
    public static final double SHARE = 0.5;
    /** A pluck's stun. */
    public static final int PLUCK_TICKS = 20;
    /** tied_off: the leash it's on (blocks from where it was hit). */
    public static final double TIED = 5;
    /** resonant_span: how long after a cast its hits still echo. */
    public static final int ECHO = 60;

    /** How far a strand of length {@code len} sags at its middle (it's taut: barely). */
    public static double sag(double len) {
        return Math.min(1.5, len * 0.04);
    }

    /** drawn_string: the share a hit gets at {@code distance} (full at {@link #REACH} and past). */
    public static double drawn(double share, double distance) {
        return share * Math.max(0, Math.min(1, distance / REACH));
    }

    /**
     * The figures among strands: each loop of three ends or more (a cycle in the graph of ends), as the list of its ends
     * in order. Strands are pairs of end ids; one loop is found per independent cycle.
     */
    public static List<List<Integer>> figures(List<int[]> strands) {
        Map<Integer, List<Integer>> adj = new HashMap<>();
        for (int[] s : strands) {
            if (s[0] == s[1]) continue;
            adj.computeIfAbsent(s[0], k -> new ArrayList<>()).add(s[1]);
            adj.computeIfAbsent(s[1], k -> new ArrayList<>()).add(s[0]);
        }
        List<List<Integer>> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        Map<Integer, Integer> parent = new HashMap<>(), depth = new HashMap<>();
        Set<Long> used = new HashSet<>();
        for (Integer root : adj.keySet()) {
            if (seen.contains(root)) continue;
            // An iterative walk; each back edge closes one loop.
            java.util.ArrayDeque<Integer> stack = new java.util.ArrayDeque<>();
            stack.push(root);
            parent.put(root, null);
            depth.put(root, 0);
            while (!stack.isEmpty()) {
                int u = stack.pop();
                if (!seen.add(u)) continue;
                for (int v : adj.get(u)) {
                    if (!seen.contains(v) && !depth.containsKey(v)) {
                        parent.put(v, u);
                        depth.put(v, depth.get(u) + 1);
                        stack.push(v);
                    } else if (seen.contains(v) && !java.util.Objects.equals(parent.get(u), v)) {
                        long key = Math.min(u, v) * 1_000_003L + Math.max(u, v);
                        if (!used.add(key)) continue;
                        List<Integer> loop = loop(u, v, parent, depth);
                        if (loop.size() >= 3) out.add(loop);
                    }
                }
            }
        }
        return out;
    }

    private static List<Integer> loop(int u, int v, Map<Integer, Integer> parent, Map<Integer, Integer> depth) {
        List<Integer> a = new ArrayList<>(), b = new ArrayList<>();
        Integer x = u, y = v;
        while (x != null && y != null && !x.equals(y)) {
            if (depth.get(x) >= depth.get(y)) {
                a.add(x);
                x = parent.get(x);
            } else {
                b.add(y);
                y = parent.get(y);
            }
        }
        if (x == null || y == null) return List.of();
        a.add(x);
        java.util.Collections.reverse(b);
        a.addAll(b);
        return a;
    }

    /** Whether (x, z) lies inside the polygon {@code xs}/{@code zs} (a figure seen from above). */
    public static boolean inside(double x, double z, double[] xs, double[] zs) {
        boolean in = false;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
            if ((zs[i] > z) != (zs[j] > z) && x < (xs[j] - xs[i]) * (z - zs[i]) / (zs[j] - zs[i]) + xs[i]) in = !in;
        }
        return in;
    }

    /** The point on segment a-b nearest p, as the fraction along it (0-1). */
    public static double along(double[] a, double[] b, double[] p) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double l2 = dx * dx + dy * dy + dz * dz;
        if (l2 < 1.0e-9) return 0;
        double t = ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy + (p[2] - a[2]) * dz) / l2;
        return Math.max(0, Math.min(1, t));
    }
}
