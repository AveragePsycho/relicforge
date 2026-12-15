package com.jams.relicforge.core.dressing;

import com.jams.relicforge.core.city.CitySite;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayList;
import java.util.List;

/**
 * Plans the growth for one chunk section (outbreak thread G). Nothing spreads and nothing ticks: what grows in a cell is
 * a fixed function of the site, the stage, the world seed and the cell. Candidate anchors sit on a jittered grid (one
 * per {@link DressRules#STEP}-block cube), so the work is a fixed ~125 anchors a section however many nooks it has. An
 * anchor is kept only in covered air beside a face; each kept anchor may grow one feature and a small film patch, up to
 * the section's caps. The same inputs always give the same plan, so a section can be re-planned for regrowth and only
 * the empty cells filled.
 */
public final class Dresser {
    private Dresser() {}

    /**
     * The plan for the 16-cube section whose lowest corner is ({@code sx}, {@code sy}, {@code sz}), in placement order.
     * {@code stage} 1..3; anything else plans nothing.
     */
    public static List<Placement> plan(DressView v, int sx, int sy, int sz, CitySite site, int stage, long seed) {
        List<Placement> out = new ArrayList<>();
        if (stage < 1 || stage > 3) return out;
        // Everything a section places stays inside it, so neighbouring sections never plan the same cell.
        DressView v0 = v;
        v = new DressView() {
            boolean in(int x, int y, int z) {
                return x >= sx && y >= sy && z >= sz && x < sx + 16 && y < sy + 16 && z < sz + 16;
            }
            @Override public boolean solid(int x, int y, int z) { return v0.solid(x, y, z); }
            @Override public boolean air(int x, int y, int z) { return in(x, y, z) && v0.air(x, y, z); }
            @Override public boolean covered(int x, int y, int z) { return v0.covered(x, y, z); }
            @Override public boolean guarded(int x, int y, int z) { return v0.guarded(x, y, z); }
        };
        LongOpenHashSet taken = new LongOpenHashSet();
        Long2IntLinkedOpenHashMap film = new Long2IntLinkedOpenHashMap();
        int features = 0, faces = 0;
        int maxF = DressRules.MAX_FEATURES[stage], maxFilm = DressRules.MAX_FILM[stage];
        int step = DressRules.STEP;
        for (int i = 0; i < 16; i += step) for (int j = 0; j < 16; j += step) for (int k = 0; k < 16; k += step) {
            int x = sx + i + jitter(seed, sx + i, sy + j, sz + k, 11);
            int y = sy + j + jitter(seed, sx + i, sy + j, sz + k, 12);
            int z = sz + k + jitter(seed, sx + i, sy + j, sz + k, 13);
            if (x >= sx + 16 || y >= sy + 16 || z >= sz + 16) continue;
            if (!open(v, x, y, z)) continue;
            int sides = sides(v, x, y, z);
            if (sides == 0) continue;
            if (h(seed, x, y, z, 1) >= DressRules.KEEP[stage]) continue;
            if (features < maxF && h(seed, x, y, z, 2) < DressRules.FEATURE[stage]) {
                int placed = feature(v, x, y, z, sides, site, stage, seed, taken, out);
                features += placed;
            }
            if (faces < maxFilm) faces += patch(v, x, y, z, stage, seed, taken, film, maxFilm - faces);
        }
        for (Long2IntLinkedOpenHashMap.Entry e : film.long2IntEntrySet()) {
            long key = e.getLongKey();
            if (taken.contains(key)) continue;
            out.add(new Placement(unX(key), unY(key), unZ(key), Growth.FILM, e.getIntValue(), stage));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------ features

    private static int feature(DressView v, int x, int y, int z, int sides, CitySite site, int stage, long seed,
                               LongOpenHashSet taken, List<Placement> out) {
        if (taken.contains(key(x, y, z))) return 0;
        boolean floor = (sides & 1 << Placement.DOWN) != 0, ceil = (sides & 1 << Placement.UP) != 0;
        int walls = sides & 0b111100;
        // weighted pick among what this spot can hold
        Growth[] all = Growth.values();
        int[] w = new int[all.length];
        int total = 0;
        for (Growth g : all) {
            int wt = DressRules.weight(site, stage, g);
            if (wt == 0) continue;
            boolean ok = switch (g.mount) {
                case FLOOR -> floor;
                case WALL -> walls != 0;
                case CEILING -> g == Growth.SAC ? ceil || (floor && DressRules.kind(site) == DressRules.Kind.HOSPITAL)
                        : ceil && (DressRules.curtainsAnywhere(site) || doorway(v, x, y, z));
                case ANY -> false;
            };
            if (g == Growth.STALK && !open(v, x, y + 1, z)) ok = false;
            if (ok) {
                w[g.ordinal()] = wt;
                total += wt;
            }
        }
        if (total == 0) return 0;
        double r = h(seed, x, y, z, 3) * total;
        Growth pick = null;
        for (Growth g : all) {
            r -= w[g.ordinal()];
            if (r < 0) {
                pick = g;
                break;
            }
        }
        if (pick == null) return 0;
        switch (pick) {
            case NEST -> {
                int axis = h(seed, x, y, z, 4) < 0.5 ? 0 : 1;
                for (int t = 0; t < 2; t++, axis ^= 1) {
                    int x2 = x + (axis == 0 ? 1 : 0), z2 = z + (axis == 1 ? 1 : 0);
                    if (open(v, x2, y, z2) && v.solid(x2, y - 1, z2) && !v.guarded(x2, y - 1, z2) && !taken.contains(key(x2, y, z2))) {
                        take(taken, x, y, z);
                        take(taken, x2, y, z2);
                        out.add(new Placement(x, y, z, Growth.NEST, axis, stage));
                        return 1;
                    }
                }
                return 0;
            }
            case BRACKET, GILLS -> {
                int wall = pickBit(walls, h(seed, x, y, z, 5));
                take(taken, x, y, z);
                out.add(new Placement(x, y, z, pick, wall, stage));
                if (pick == Growth.GILLS) { // climb the wall up to two more blocks
                    int[] d = Placement.DIR[wall];
                    for (int up = 1; up <= stage - 1; up++) {
                        int yy = y + up;
                        if (!open(v, x, yy, z) || !v.solid(x + d[0], yy, z + d[2]) || v.guarded(x + d[0], yy, z + d[2])
                                || taken.contains(key(x, yy, z))) break;
                        take(taken, x, yy, z);
                        out.add(new Placement(x, yy, z, Growth.GILLS, wall, stage));
                    }
                }
                return 1;
            }
            case STALK -> {
                take(taken, x, y, z);
                take(taken, x, y + 1, z);
                out.add(new Placement(x, y, z, Growth.STALK, 0, stage));
                return 1;
            }
            case SAC -> {
                take(taken, x, y, z);
                out.add(new Placement(x, y, z, Growth.SAC, ceil ? Placement.UP : Placement.DOWN, stage));
                return 1;
            }
            default -> {
                take(taken, x, y, z);
                out.add(new Placement(x, y, z, pick, 0, stage));
                return 1;
            }
        }
    }

    /** Ceiling cell between two walls (a doorway or a narrow hall): solid both sides on x or on z. */
    static boolean doorway(DressView v, int x, int y, int z) {
        return (v.solid(x - 1, y, z) && v.solid(x + 1, y, z)) || (v.solid(x, y, z - 1) && v.solid(x, y, z + 1));
    }

    // ------------------------------------------------------------------------------------------ film

    /** A small patch round an anchor: breadth-first over open cells within reach, film on their solid faces. */
    private static int patch(DressView v, int x0, int y0, int z0, int stage, long seed, LongOpenHashSet taken,
                             Long2IntLinkedOpenHashMap film, int budget) {
        int reach = DressRules.PATCH_REACH[stage], max = Math.min(budget, DressRules.PATCH_FACES[stage]);
        int added = 0;
        long[] queue = new long[64];
        int head = 0, tail = 0;
        LongOpenHashSet seen = new LongOpenHashSet();
        queue[tail++] = key(x0, y0, z0);
        seen.add(queue[0]);
        while (head < tail && added < max) {
            long c = queue[head++];
            int x = unX(c), y = unY(c), z = unZ(c);
            if (!taken.contains(c)) {
                int sides = sides(v, x, y, z);
                int have = film.getOrDefault(c, 0);
                for (int f = 0; f < 6 && added < max; f++) {
                    if ((sides & 1 << f) == 0 || (have & 1 << f) != 0) continue;
                    if (h(seed, x, y, z, 20 + f) > 0.55 + 0.15 * stage) continue;
                    have |= 1 << f;
                    added++;
                }
                if (have != 0) film.put(c, have);
            }
            for (int[] d : Placement.DIR) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (Math.abs(nx - x0) + Math.abs(ny - y0) + Math.abs(nz - z0) > reach) continue;
                long n = key(nx, ny, nz);
                if (tail >= queue.length || !seen.add(n) || !open(v, nx, ny, nz)) continue;
                queue[tail++] = n;
            }
        }
        return added;
    }

    // ------------------------------------------------------------------------------------------ helpers

    /** Covered, unguarded air: somewhere growth may stand. */
    static boolean open(DressView v, int x, int y, int z) {
        return v.air(x, y, z) && v.covered(x, y, z) && !v.guarded(x, y, z);
    }

    /** Bit per face (Placement.DOWN..EAST) whose neighbour is a solid, unguarded block. */
    static int sides(DressView v, int x, int y, int z) {
        int m = 0;
        for (int f = 0; f < 6; f++) {
            int[] d = Placement.DIR[f];
            int nx = x + d[0], ny = y + d[1], nz = z + d[2];
            if (v.solid(nx, ny, nz) && !v.guarded(nx, ny, nz)) m |= 1 << f;
        }
        return m;
    }

    private static int pickBit(int mask, double r) {
        int n = Integer.bitCount(mask), k = Math.min(n - 1, (int) (r * n));
        for (int b = 0; b < 6; b++) if ((mask & 1 << b) != 0 && k-- == 0) return b;
        return Integer.numberOfTrailingZeros(mask);
    }

    private static void take(LongOpenHashSet taken, int x, int y, int z) {
        taken.add(key(x, y, z));
    }

    private static int jitter(long seed, int x, int y, int z, int salt) {
        return (int) (h(seed, x, y, z, salt) * DressRules.STEP);
    }

    /** Deterministic hash of a cell to [0, 1). */
    public static double h(long seed, int x, int y, int z, int salt) {
        long k = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0xD6E8FEB86659FD93L);
        k ^= k >>> 33; k *= 0xff51afd7ed558ccdL; k ^= k >>> 33; k *= 0xc4ceb9fe1a85ec53L; k ^= k >>> 33;
        return (k >>> 11) * 0x1.0p-53;
    }

    public static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | ((long) y & 0xFFF);
    }

    public static int unX(long k) {
        return (int) (k >> 38);
    }

    public static int unZ(long k) {
        return (int) (k << 26 >> 38);
    }

    public static int unY(long k) {
        return (int) (k << 52 >> 52);
    }
}
