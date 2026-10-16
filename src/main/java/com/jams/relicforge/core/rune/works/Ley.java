package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.axis.SynergyTable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * Ley lines (grand works step 4, rf405; design automation/grand-runeworks-design.md 2.4): hidden rivers of Mana under
 * the world, nothing but numbers from the world's seed (no blocks). Two families of long, gently curving lines, each
 * where a smooth noise field crosses zero (so a few hundred blocks apart); a line's strength, 0.3 to 1.0, drifts slowly
 * along it, and where lines of both families cross is a convergence (up to twice the flow). A Ley Wellspring taps one:
 * its flow is {@link #flow}. Pure.
 */
public final class Ley {
    private Ley() {}

    /** How wide the noise's waves are (blocks): lines come a few hundred blocks apart. */
    public static final double WAVE = 420, STRENGTH_WAVE = 1600;
    /** How near a line counts as on it, and how near the other family's line makes a convergence (full at 0). */
    public static final double ON = 4, CONVERGE = 32;
    /** The least and most a line's strength comes to. */
    public static final double WEAKEST = 0.3, STRONGEST = 1.0;

    /**
     * What the ley is like at a spot.
     *
     * @param distance    blocks to the nearest line (an estimate, good near one)
     * @param family      which family that line is (0 or 1)
     * @param strength    its strength there
     * @param convergence 1, up to 2 where the other family's line crosses near
     * @param dirX        the way to walk to reach it (unit, x)
     * @param dirZ        and z
     */
    public record Spot(double distance, int family, double strength, double convergence, double dirX, double dirZ) {
        public boolean on() {
            return distance <= ON;
        }
    }

    /** The ley at (x, z) for a world {@code seed} and a dimension's own salt. */
    public static Spot at(long seed, long salt, double x, double z) {
        double[] a = line(seed ^ salt, 0, x, z), b = line(seed ^ salt, 1, x, z);
        boolean first = a[0] <= b[0];
        double[] near = first ? a : b, other = first ? b : a;
        double s = noise(seed ^ salt ^ 0x5EEDL, x / STRENGTH_WAVE, z / STRENGTH_WAVE);
        double strength = WEAKEST + (STRONGEST - WEAKEST) * (s * 0.5 + 0.5);
        double convergence = 1 + Math.max(0, Math.min(1, 1 - other[0] / CONVERGE));
        return new Spot(near[0], first ? 0 : 1, strength, convergence, near[1], near[2]);
    }

    /** One family's field at (x, z): {distance to its zero, way to it x, z}. */
    private static double[] line(long seed, int family, double x, double z) {
        // The second family's field is turned a third of a turn, so its lines run across the first's.
        double u = x, v = z;
        if (family == 1) {
            u = x * -0.5 - z * 0.8660254;
            v = x * 0.8660254 - z * 0.5;
        }
        long s = seed + family * 0x9E3779B97F4A7C15L;
        double f = noise(s, u / WAVE, v / WAVE);
        double fu = (noise(s, (u + 1) / WAVE, v / WAVE) - noise(s, (u - 1) / WAVE, v / WAVE)) / 2;
        double fv = (noise(s, u / WAVE, (v + 1) / WAVE) - noise(s, u / WAVE, (v - 1) / WAVE)) / 2;
        double g = Math.sqrt(fu * fu + fv * fv);
        if (g < 1e-9) return new double[] {Double.MAX_VALUE, 0, 0};
        // The way down the field toward zero, turned back from u, v into x, z.
        double du = -Math.signum(f) * fu / g, dv = -Math.signum(f) * fv / g;
        double dx = du, dz = dv;
        if (family == 1) {
            dx = du * -0.5 + dv * 0.8660254;
            dz = du * -0.8660254 + dv * -0.5;
        }
        return new double[] {Math.abs(f) / g, dx, dz};
    }

    /** Smooth value noise, -1 to 1. */
    static double noise(long seed, double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double a = hash(seed, ix, iz), b = hash(seed, ix + 1, iz), c = hash(seed, ix, iz + 1), d = hash(seed, ix + 1, iz + 1);
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
    }

    private static double hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
        h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    // --- a Wellspring's flow ------------------------------------------------------------------------------

    /** The most a Wellspring gives, Mana a second (Jams, G5A: about three Anchors at a great convergence). */
    public static final double CAP = 20;
    /** The biggest loop (each way, blocks) a Wellspring counts. */
    public static final int MAX_LOOP = 128;
    /** Tuning: each pair of neighbouring pillars whose elements synergise, and each clashing (steam) pair. */
    public static final double SYNERGY = 0.10, STEAM = 0.25;
    /** Fewest and most pillars that tune it. */
    public static final int MIN_PILLARS = 4, MAX_PILLARS = 8;

    /** Mana a second: strength x convergence x the root of the loop's area / 10 x tuning x the day's rhythm, capped. */
    public static double flow(double strength, double convergence, int area, double tuning, double rhythm) {
        return Math.min(CAP, strength * convergence * Math.sqrt(Math.max(0, area)) / 10 * tuning * rhythm);
    }

    /**
     * The ley's swell and ebb: highest at dawn and dusk (x1.5), lowest at noon and midnight (x0.5), and a full moon
     * x1.5, a new moon x0.5. {@code dayTime} is ticks into the day (0 sunrise), {@code moon} the phase (0 full, 4 new).
     */
    public static double rhythm(long dayTime, int moon) {
        double day = 1 + 0.5 * Math.cos(4 * Math.PI * Math.floorMod(dayTime, 24000L) / 24000.0);
        double night = 1 + 0.5 * Math.cos(2 * Math.PI * Math.floorMod(moon, 8) / 8.0);
        return day * night;
    }

    /**
     * Tuning by the pillars' elements in order round the loop (null for a pillar with none): each neighbouring pair
     * that synergises adds {@link #SYNERGY}, each that clashes {@link #STEAM}. Fewer than {@link #MIN_PILLARS} tune
     * nothing; past {@link #MAX_PILLARS} the rest don't count.
     */
    public static double tuning(List<String> ring, SynergyTable table) {
        int n = Math.min(ring.size(), MAX_PILLARS);
        if (n < MIN_PILLARS) return 1;
        double t = 1;
        for (int i = 0; i < n; i++) {
            String a = ring.get(i), b = ring.get((i + 1) % n);
            if (a == null || b == null) continue;
            int score = table.score(a, b);
            if (score > 0) t += SYNERGY;
            else if (score < 0) t += STEAM;
        }
        return t;
    }

    /** Whether {@code ring} has a clashing neighbour pair (its pillars crack). */
    public static boolean steams(List<String> ring, SynergyTable table) {
        int n = Math.min(ring.size(), MAX_PILLARS);
        if (n < MIN_PILLARS) return false;
        for (int i = 0; i < n; i++) {
            String a = ring.get(i), b = ring.get((i + 1) % n);
            if (a != null && b != null && table.score(a, b) < 0) return true;
        }
        return false;
    }

    /**
     * The area (columns) a loop encloses round the tap at (tx, tz): the loop is the columns its conduits stand in
     * ({@code loop}, packed by {@link #pack}); 0 if it doesn't close round the tap or is bigger than
     * {@link #MAX_LOOP} either way. Only the ground round the tap counts, not other pockets the network closes.
     */
    public static int enclosed(Set<Long> loop, int tx, int tz) {
        if (loop.isEmpty()) return 0;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long p : loop) {
            int x = (int) (p >> 32), z = (int) p;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            z0 = Math.min(z0, z);
            z1 = Math.max(z1, z);
        }
        if (x1 - x0 + 1 > MAX_LOOP || z1 - z0 + 1 > MAX_LOOP) return 0;
        if (tx <= x0 || tx >= x1 || tz <= z0 || tz >= z1 || loop.contains(pack(tx, tz))) return 0;
        // Flood from the tap: if it gets out past the loop it isn't closed; what it reaches is the ground inside.
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        boolean[] seen = new boolean[w * d];
        Deque<int[]> todo = new ArrayDeque<>();
        todo.add(new int[] {tx, tz});
        seen[(tx - x0) * d + (tz - z0)] = true;
        int inside = 0;
        while (!todo.isEmpty()) {
            int[] c = todo.poll();
            inside++;
            for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + s[0], z = c[1] + s[1];
                if (loop.contains(pack(x, z))) continue;
                if (x <= x0 - 1 || x >= x1 + 1 || z <= z0 - 1 || z >= z1 + 1) return 0;
                int i = (x - x0) * d + (z - z0);
                if (seen[i]) continue;
                seen[i] = true;
                todo.add(new int[] {x, z});
            }
        }
        return inside;
    }

    public static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
