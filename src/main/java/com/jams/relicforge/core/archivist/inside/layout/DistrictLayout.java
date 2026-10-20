package com.jams.relicforge.core.archivist.inside.layout;

import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One district of one ring as a seeded layout (blight/archivist-inside-design.md G1A-G4A): its walking layer block by
 * block on each floor ({@link Ground}), the chain of segments it was built from, the organs set in their sockets, the
 * obstacles, and the stairs, ladders and lifts between floors. Pure: the same (world seed, ring, district) always gives
 * the same layout. A prototype for previews and tests; nothing in the generator or the server reads it yet.
 *
 * <p>Positions are local: {@code l} along the district from its bulkhead (0 .. {@link #len}), {@code z} across from
 * the band's middle (-{@link #half} .. {@link #half}), {@code floor} 0 for the ground (ring two has four).
 */
public final class DistrictLayout {
    /** What stands in a socket. Graft slots are ring one's only (where taken ground is set down). */
    public enum Thing {
        DOOR(Kind.DOOR), EYE(Kind.SOCKET), BATTERY(Kind.BATTERY), SPAWNER(Kind.SPAWNER), WELL(Kind.WELL), PAD(Kind.PAD),
        INDEX(Kind.INDEX), GRAFT(null);

        /** The ring's feature kind it becomes, or null for a graft slot. */
        public final Kind kind;

        Thing(Kind kind) {
            this.kind = kind;
        }
    }

    /** A segment on the main way, or one of a fork's two ways. */
    public enum Lane { MAIN, SHORT, LONG }

    /** A piece of the chain: its pool type, its span along (l0 inclusive, l1 exclusive) and across. */
    public record Segment(String type, int l0, int l1, Lane lane, int z0, int z1) {}

    /** An organ in its socket: centred on block (l, z) of its floor, with its footprint's radius. */
    public record Spot(Thing thing, int index, int floor, int l, int z, int radius) {}

    /** An obstacle, for naming on maps: its type and its box (half open). {@code guard}: it holds the fork's short way. */
    public record Obstacle(String type, int floor, int l0, int z0, int l1, int z1, boolean guard) {}

    public enum Way { STAIRS, LADDER, LIFT }

    /** A way between floors, block (la, za) of floor a to block (lb, zb) of floor b; walked both ways. */
    public record Link(Way way, int floorA, int la, int za, int floorB, int lb, int zb) {}

    public final int ring, district, len, half, floors;
    private final byte[] ground;
    private final boolean[] guard;
    public final List<Segment> segments = new ArrayList<>();
    public final List<Spot> spots = new ArrayList<>();
    public final List<Obstacle> obstacles = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();

    DistrictLayout(int ring, int district, int len, int half, int floors, Ground fill) {
        this.ring = ring;
        this.district = district;
        this.len = len;
        this.half = half;
        this.floors = floors;
        ground = new byte[floors * len * half * 2];
        guard = new boolean[ground.length];
        Arrays.fill(ground, (byte) fill.ordinal());
    }

    // ---- the walking layer ----------------------------------------------------------------------------------------

    public boolean in(int f, int l, int z) {
        return f >= 0 && f < floors && l >= 0 && l < len && z >= -half && z < half;
    }

    int idx(int f, int l, int z) {
        return (f * len + l) * half * 2 + z + half;
    }

    public int cells() {
        return ground.length;
    }

    public Ground ground(int f, int l, int z) {
        return in(f, l, z) ? Ground.VALUES[ground[idx(f, l, z)]] : Ground.VOID;
    }

    void set(int f, int l, int z, Ground g) {
        if (in(f, l, z)) ground[idx(f, l, z)] = (byte) g.ordinal();
    }

    /** Fills the box l0..l1, z0..z1 (half open). */
    void rect(int f, int l0, int z0, int l1, int z1, Ground g) {
        for (int l = l0; l < l1; l++) for (int z = z0; z < z1; z++) set(f, l, z, g);
    }

    /** Fills every block whose middle is within {@code r} of block (lc, zc)'s. */
    void disc(int f, int lc, int zc, double r, Ground g) {
        int k = (int) Math.ceil(r);
        for (int dl = -k; dl <= k; dl++) for (int dz = -k; dz <= k; dz++) if (dl * dl + dz * dz <= r * r) set(f, lc + dl, zc + dz, g);
    }

    /** Whether this block holds the fork's short way (walked only when the guard is braved). */
    public boolean guarded(int f, int l, int z) {
        return in(f, l, z) && guard[idx(f, l, z)];
    }

    void guardRect(int f, int l0, int z0, int l1, int z1) {
        for (int l = l0; l < l1; l++) for (int z = z0; z < z1; z++) if (in(f, l, z)) guard[idx(f, l, z)] = true;
    }

    // ---- sockets --------------------------------------------------------------------------------------------------

    public Spot spot(Thing t, int index) {
        for (Spot s : spots) if (s.thing == t && s.index == index) return s;
        return null;
    }

    public List<Spot> spots(Thing t) {
        List<Spot> out = new ArrayList<>();
        for (Spot s : spots) if (s.thing == t) out.add(s);
        return out;
    }

    public int count(Thing t) {
        return spots(t).size();
    }

    /** Whether every block of a footprint is plain floor. */
    boolean clear(int f, int l, int z, int r) {
        for (int dl = -r; dl <= r; dl++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dl * dl + dz * dz > r * r) continue;
                if (ground(f, l + dl, z + dz) != Ground.FLOOR) return false;
            }
        }
        return true;
    }

    /** Whether two footprints stand apart by at least {@code gap} (the door stands across the bulkhead, l 0..2). */
    public static boolean apart(Spot a, Spot b, int gap) {
        if (a.floor != b.floor) return true;
        if (a.thing == Thing.DOOR) return b.l - b.radius >= 3 + gap - 1;
        if (b.thing == Thing.DOOR) return a.l - a.radius >= 3 + gap - 1;
        return Math.hypot(a.l - b.l, a.z - b.z) >= a.radius + b.radius + gap;
    }

    boolean apart(Spot s, int gap) {
        for (Spot o : spots) if (!apart(o, s, gap)) return false;
        return true;
    }

    /**
     * Sets a thing into a socket: a clear footprint of plain floor within l lo..hi, z zlo..zhi, apart from what's set,
     * and on ground walked to from the door ({@code reach}, may be null). Tries the box, then anywhere in the district.
     */
    Spot place(Thing t, int index, int f, int lo, int hi, int zlo, int zhi, int r, Random rnd, int[] reach) {
        for (int pass = 0; pass < 2; pass++) {
            int a = pass == 0 ? lo : 0, b = pass == 0 ? hi : len, c = pass == 0 ? zlo : -half, d = pass == 0 ? zhi : half;
            for (int tries = 0; tries < 3000; tries++) {
                int l = a + rnd.nextInt(Math.max(1, b - a)), z = c + rnd.nextInt(Math.max(1, d - c));
                Spot s = new Spot(t, index, f, l, z, r);
                if (clear(f, l, z, r) && apart(s, 2) && (reach == null || reach[idx(f, l, z)] >= 0)) {
                    spots.add(s);
                    return s;
                }
            }
        }
        throw new IllegalStateException("no socket for " + t + " " + index + " in ring " + ring + " district " + district);
    }

    /**
     * Opens a socket of plain floor, radius r, inside the box (preferring its middle), where the ground is floor or a
     * field you walk through (a thicket, a cyst field): never over a wall, a gap or a gate, so the obstacle still stands.
     * Its middle {l, z}, or null if there's no room.
     */
    int[] pocket(int f, int l0, int l1, int z0, int z1, int r, Random rnd) {
        for (int tries = 0; tries < 600; tries++) {
            boolean middle = tries < 300;
            int a = middle ? l0 + (l1 - l0) / 4 : l0 + r, b = middle ? l1 - (l1 - l0) / 4 : l1 - r;
            int c = middle ? z0 + (z1 - z0) / 4 : z0 + r, d = middle ? z1 - (z1 - z0) / 4 : z1 - r;
            if (b <= a || d <= c) continue;
            int l = a + rnd.nextInt(b - a), z = c + rnd.nextInt(d - c);
            boolean ok = true;
            for (int dl = -r - 1; dl <= r + 1 && ok; dl++) {
                for (int dz = -r - 1; dz <= r + 1 && ok; dz++) {
                    if (dl * dl + dz * dz > (r + 1) * (r + 1)) continue;
                    Ground g = ground(f, l + dl, z + dz);
                    ok = l + dl >= l0 && l + dl < l1 && z + dz >= z0 && z + dz < z1 && (g == Ground.FLOOR || g == Ground.THICKET || g == Ground.CYST);
                }
            }
            if (!ok) continue;
            disc(f, l, z, r + 0.5, Ground.FLOOR);
            return new int[] {l, z};
        }
        return null;
    }

    // ---- walking it -----------------------------------------------------------------------------------------------

    /**
     * Steps from block (l, z) of floor f to every block, walking four ways over walkable ground and along links;
     * -1 where it can't be reached. With {@code braveGuard} false the fork's short way is left alone.
     */
    public int[] reach(int f, int l, int z, boolean braveGuard) {
        int[] dist = new int[ground.length];
        Arrays.fill(dist, -1);
        if (!walk(f, l, z, braveGuard)) return dist;
        Map<Integer, List<Integer>> up = new HashMap<>();
        for (Link k : links) {
            int a = idx(k.floorA, k.la, k.za), b = idx(k.floorB, k.lb, k.zb);
            up.computeIfAbsent(a, q -> new ArrayList<>()).add(b);
            up.computeIfAbsent(b, q -> new ArrayList<>()).add(a);
        }
        ArrayDeque<int[]> q = new ArrayDeque<>();
        dist[idx(f, l, z)] = 0;
        q.add(new int[] {f, l, z});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int here = idx(c[0], c[1], c[2]), d = dist[here];
            for (int[] dd : dirs) {
                int nl = c[1] + dd[0], nz = c[2] + dd[1];
                if (!walk(c[0], nl, nz, braveGuard)) continue;
                int n = idx(c[0], nl, nz);
                if (dist[n] >= 0) continue;
                dist[n] = d + 1;
                q.add(new int[] {c[0], nl, nz});
            }
            List<Integer> to = up.get(here);
            if (to == null) continue;
            for (int n : to) {
                if (dist[n] >= 0) continue;
                int nf = n / (len * half * 2), rest = n % (len * half * 2);
                int nl = rest / (half * 2), nz = rest % (half * 2) - half;
                if (!walk(nf, nl, nz, braveGuard)) continue;
                dist[n] = d + 1;
                q.add(new int[] {nf, nl, nz});
            }
        }
        return dist;
    }

    public boolean walk(int f, int l, int z, boolean braveGuard) {
        if (!in(f, l, z)) return false;
        int i = idx(f, l, z);
        return Ground.VALUES[ground[i]].walk && (braveGuard || !guard[i]);
    }

    /** From the door, every block's steps (the door's middle, just past its bulkhead). */
    public int[] fromDoor(boolean braveGuard) {
        return reach(0, 3, 0, braveGuard);
    }

    public int dist(int[] d, int f, int l, int z) {
        return in(f, l, z) ? d[idx(f, l, z)] : -1;
    }

    /** The shortest walk from the door to block (f, l, z) as {floor, l, z} steps, or an empty list. */
    public List<int[]> route(int f, int l, int z, boolean braveGuard) {
        int[] d = reach(f, l, z, braveGuard);
        List<int[]> out = new ArrayList<>();
        int cf = 0, cl = 3, cz = 0;
        if (dist(d, cf, cl, cz) < 0) return out;
        Map<Integer, List<int[]>> up = new HashMap<>();
        for (Link k : links) {
            up.computeIfAbsent(idx(k.floorA, k.la, k.za), q -> new ArrayList<>()).add(new int[] {k.floorB, k.lb, k.zb});
            up.computeIfAbsent(idx(k.floorB, k.lb, k.zb), q -> new ArrayList<>()).add(new int[] {k.floorA, k.la, k.za});
        }
        out.add(new int[] {cf, cl, cz});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (dist(d, cf, cl, cz) > 0) {
            int want = dist(d, cf, cl, cz) - 1;
            int[] next = null;
            for (int[] dd : dirs) if (dist(d, cf, cl + dd[0], cz + dd[1]) == want) { next = new int[] {cf, cl + dd[0], cz + dd[1]}; break; }
            if (next == null) {
                List<int[]> to = up.get(idx(cf, cl, cz));
                if (to != null) for (int[] n : to) if (dist(d, n[0], n[1], n[2]) == want) { next = n; break; }
            }
            if (next == null) break;
            cf = next[0]; cl = next[1]; cz = next[2];
            out.add(next);
        }
        return out;
    }

    // ---- the roll -------------------------------------------------------------------------------------------------

    /** The district's dice: the world's seed, the ring and the district stirred together (G1A). */
    public static Random roll(long worldSeed, int ring, int district) {
        long h = mix(worldSeed ^ mix(0x5EEDL * 31 + ring * 0x9E3779B97F4A7C15L + district * 0xC2B2AE3D27D4EB4FL));
        return new Random(h);
    }

    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Spreads {@code n} pieces over {@code total} blocks by rolled weights (each at least {@code min}); extra weight on one. */
    static int[] split(int total, int n, int min, int heavy, double heavyWeight, Random rnd) {
        double[] w = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) {
            w[i] = (0.8 + rnd.nextDouble() * 0.4) * (i == heavy ? heavyWeight : 1);
            sum += w[i];
        }
        int[] out = new int[n];
        int used = 0;
        for (int i = 0; i < n; i++) {
            out[i] = Math.max(min, (int) Math.round(total * w[i] / sum));
            used += out[i];
        }
        // the last takes up the rounding (kept at its minimum by trimming the longest)
        out[n - 1] += total - used;
        while (out[n - 1] < min) {
            int big = 0;
            for (int i = 1; i < n - 1; i++) if (out[i] > out[big]) big = i;
            out[big]--;
            out[n - 1]++;
        }
        return out;
    }
}
