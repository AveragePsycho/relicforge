package com.jams.relicforge.core.dressing;

import com.jams.relicforge.core.city.CitySite;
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
        int features = 0;
        int maxF = DressRules.MAX_FEATURES[stage];
        // 1. Colonies: a few spots per room where growth crowds together (the mockups' look), with the film thickest
        //    round them. Their centres sit on a coarse jittered grid that runs on across sections.
        List<int[]> colonies = new ArrayList<>();
        int cs = DressRules.COLONY_STEP;
        for (int gx = Math.floorDiv(sx - cs, cs); gx * cs < sx + 16 + cs; gx++)
            for (int gy = Math.floorDiv(sy - cs, cs); gy * cs < sy + 16 + cs; gy++)
                for (int gz = Math.floorDiv(sz - cs, cs); gz * cs < sz + 16 + cs; gz++) {
                    int x = gx * cs + (int) (h(seed, gx, gy, gz, 41) * cs);
                    int y = gy * cs + (int) (h(seed, gx, gy, gz, 42) * cs);
                    int z = gz * cs + (int) (h(seed, gx, gy, gz, 43) * cs);
                    if (h(seed, gx, gy, gz, 44) >= DressRules.COLONY_KEEP[stage]) continue;
                    // settle onto a floor: drop through air up to the grid step
                    int yy = y;
                    while (yy > y - cs && v0.air(x, yy - 1, z)) yy--;
                    if (!open(v0, x, yy, z)) continue;
                    // slide into the most enclosed cell nearby (a corner, the foot of a wall): growth gathers there
                    int bx = x, bz = z, best = Integer.bitCount(sides(v0, x, yy, z));
                    for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                        if (!open(v0, x + dx, yy, z + dz) || !v0.solid(x + dx, yy - 1, z + dz)) continue;
                        int n = Integer.bitCount(sides(v0, x + dx, yy, z + dz)) * 4 - Math.abs(dx) - Math.abs(dz);
                        if (n > best * 4 - Math.abs(bx - x) - Math.abs(bz - z)) {
                            best = Integer.bitCount(sides(v0, x + dx, yy, z + dz));
                            bx = x + dx;
                            bz = z + dz;
                        }
                    }
                    if (best == 0) continue;
                    colonies.add(new int[]{bx, yy, bz});
                }
        int[] heroes = {DressRules.MAX_HEROES[stage]};
        for (int[] c : colonies) {
            if (features >= maxF) break;
            if (c[0] < sx || c[1] < sy || c[2] < sz || c[0] >= sx + 16 || c[1] >= sy + 16 || c[2] >= sz + 16) continue;
            features += colony(v, c[0], c[1], c[2], site, stage, seed, taken, out, maxF - features, heroes);
        }
        // 2. Scattered singles between the colonies.
        int step = DressRules.STEP;
        for (int i = 0; i < 16; i += step) for (int j = 0; j < 16; j += step) for (int k = 0; k < 16; k += step) {
            if (features >= maxF) break;
            int x = sx + i + jitter(seed, sx + i, sy + j, sz + k, 11);
            int y = sy + j + jitter(seed, sx + i, sy + j, sz + k, 12);
            int z = sz + k + jitter(seed, sx + i, sy + j, sz + k, 13);
            if (x >= sx + 16 || y >= sy + 16 || z >= sz + 16) continue;
            if (!open(v, x, y, z)) continue;
            int sides = sides(v, x, y, z);
            if (sides == 0) continue;
            if (h(seed, x, y, z, 1) >= DressRules.KEEP[stage] || h(seed, x, y, z, 2) >= DressRules.FEATURE[stage]) continue;
            int before = out.size();
            int got = feature(v, x, y, z, sides, site, stage, stage, heroes[0] <= 0, seed, taken, out);
            if (got > 0 && out.get(before).growth().hero) heroes[0]--;
            features += got;
        }
        // 3. Shelves up the walls (brackets; gill tiers underground), scattered at any height like the mockups.
        for (int y = sy; y < sy + 16 && features < maxF; y++) for (int x = sx; x < sx + 16; x++) for (int z = sz; z < sz + 16; z++) {
            if (features >= maxF) break;
            if (h(seed, x, y, z, 61) >= DressRules.WALL_RATE[stage]) continue;
            if (!open(v, x, y, z) || taken.contains(key(x, y, z))) continue;
            int walls = sides(v, x, y, z) & 0b111100;
            if (walls == 0) continue;
            features += feature(v, x, y, z, walls, site, stage, h(seed, x, y, z, 62) < 0.5 ? stage : Math.max(1, stage - 1), true, seed, taken, out);
        }
        // 4. Film over every open face the cluster pattern reaches, thicker near colonies, thinner up the walls.
        int faces = 0, maxFilm = DressRules.MAX_FILM[stage];
        for (int y = sy; y < sy + 16; y++) for (int x = sx; x < sx + 16; x++) for (int z = sz; z < sz + 16; z++) {
            if (faces >= maxFilm) break;
            if (!open(v, x, y, z)) continue;
            int sides = sides(v, x, y, z);
            if (sides == 0 || taken.contains(key(x, y, z))) continue;
            double n = cluster(seed, x, y, z);
            double near = 0;
            for (int[] c : colonies) {
                double d = Math.abs(c[0] - x) + Math.abs(c[1] - y) * 0.7 + Math.abs(c[2] - z);
                if (d < DressRules.COLONY_FILM_REACH) near = Math.max(near, 1 - d / DressRules.COLONY_FILM_REACH);
            }
            double cover = DressRules.COVER[stage] + DressRules.COLONY_FILM_BOOST * near;
            int mask = 0;
            double depth = 0;
            int up = 0;   // blocks above the floor (the film thins up the walls, as in the mockups)
            while (up < 4 && v0.air(x, y - up - 1, z)) up++;
            double rise = Math.max(0.25, 1 - DressRules.RISE_FALLOFF * up);
            for (int f = 0; f < 6; f++) {
                if ((sides & 1 << f) == 0) continue;
                double w = f == Placement.DOWN ? DressRules.FLOOR_WEIGHT : f == Placement.UP ? DressRules.CEILING_WEIGHT : DressRules.WALL_WEIGHT * rise;
                double edge = cover * w - (n * 0.85 + h(seed, x, y, z, 20 + f) * 0.15);
                if (edge <= 0) continue;
                mask |= 1 << f;
                depth = Math.max(depth, edge);
            }
            if (mask == 0) continue;
            faces += Integer.bitCount(mask);
            // the thick middle of a patch at the stage's own tier, its ragged edge thinner
            // thick in the middle of a patch, thinner at its ragged edge; a colony's heart one tier thicker
            int tier = depth > 0.32 ? Math.max(2, stage) : depth > 0.12 ? Math.max(1, stage - 1) : Math.max(1, stage - 2);
            if (near > 0.6 && depth > 0.2) tier = Math.min(3, stage + 1);
            out.add(new Placement(x, y, z, Growth.FILM, mask, tier));
        }
        return out;
    }

    /** Smooth cluster pattern in [0, 1): two octaves of value noise, so film lies in colonies, not dots. */
    static double cluster(long seed, int x, int y, int z) {
        double a = value(seed, x, y, z, 5.0, 51), b = value(seed, x, y, z, 2.0, 52);
        double n = a * 0.72 + b * 0.28;
        // spread the bunched middle of summed noise back over 0..1 so COVER reads as a share of faces
        return Math.min(0.999, Math.max(0, (n - 0.5) * 1.9 + 0.5));
    }

    private static double value(long seed, int x, int y, int z, double scale, int salt) {
        double fx = x / scale, fy = y / scale, fz = z / scale;
        int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy), z0 = (int) Math.floor(fz);
        double tx = smooth(fx - x0), ty = smooth(fy - y0), tz = smooth(fz - z0);
        double c000 = h(seed, x0, y0, z0, salt), c100 = h(seed, x0 + 1, y0, z0, salt), c010 = h(seed, x0, y0 + 1, z0, salt),
                c110 = h(seed, x0 + 1, y0 + 1, z0, salt), c001 = h(seed, x0, y0, z0 + 1, salt), c101 = h(seed, x0 + 1, y0, z0 + 1, salt),
                c011 = h(seed, x0, y0 + 1, z0 + 1, salt), c111 = h(seed, x0 + 1, y0 + 1, z0 + 1, salt);
        double a = lerp(lerp(c000, c100, tx), lerp(c010, c110, tx), ty), b = lerp(lerp(c001, c101, tx), lerp(c011, c111, tx), ty);
        return lerp(a, b, tz);
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** A colony round ({@code x}, {@code y}, {@code z}): growths packed into the open cells nearby, the core at full tier. */
    private static int colony(DressView v, int x0, int y0, int z0, CitySite site, int stage, long seed, LongOpenHashSet taken,
                              List<Placement> out, int budget, int[] heroes) {
        int want = DressRules.COLONY_MIN[stage] + (int) (h(seed, x0, y0, z0, 45) * (DressRules.COLONY_MAX[stage] - DressRules.COLONY_MIN[stage] + 1));
        want = Math.min(want, budget);
        int reach = DressRules.COLONY_REACH[stage];
        int placed = 0;
        boolean hero = heroes[0] <= 0;
        long[] queue = new long[256];
        int head = 0, tail = 0;
        LongOpenHashSet seen = new LongOpenHashSet();
        queue[tail++] = key(x0, y0, z0);
        seen.add(queue[0]);
        while (head < tail && placed < want) {
            long c = queue[head++];
            int x = unX(c), y = unY(c), z = unZ(c);
            int dist = Math.abs(x - x0) + Math.abs(y - y0) + Math.abs(z - z0);
            int sides = sides(v, x, y, z);
            if (sides != 0 && !taken.contains(c) && h(seed, x, y, z, 46) < 0.8 - 0.12 * dist) {
                int tier = dist <= 1 ? stage : Math.max(1, stage - (dist >= 3 ? 2 : 1));
                int before = out.size();
                int got = feature(v, x, y, z, sides, site, stage, tier, hero, seed, taken, out);
                if (got > 0) {
                    placed += got;
                    Growth g = out.get(before).growth();
                    if (g.hero) {
                        hero = true;
                        heroes[0]--;
                    }
                }
            }
            for (int[] d : Placement.DIR) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (Math.abs(nx - x0) + Math.abs(ny - y0) + Math.abs(nz - z0) > reach) continue;
                long n = key(nx, ny, nz);
                if (tail >= queue.length || !seen.add(n) || !open(v, nx, ny, nz)) continue;
                queue[tail++] = n;
            }
        }
        return placed;
    }

    // ------------------------------------------------------------------------------------------ features

    private static int feature(DressView v, int x, int y, int z, int sides, CitySite site, int stage, int tier, boolean noHero,
                               long seed, LongOpenHashSet taken, List<Placement> out) {
        if (taken.contains(key(x, y, z))) return 0;
        boolean floor = (sides & 1 << Placement.DOWN) != 0, ceil = (sides & 1 << Placement.UP) != 0;
        int walls = sides & 0b111100;
        // weighted pick among what this spot can hold
        Growth[] all = Growth.values();
        int[] w = new int[all.length];
        int total = 0;
        for (Growth g : all) {
            int wt = DressRules.weight(site, stage, g);
            if (wt == 0 || (noHero && g.hero)) continue;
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
                        out.add(new Placement(x, y, z, Growth.NEST, axis, tier));
                        return 1;
                    }
                }
                return 0;
            }
            case BRACKET, GILLS -> {
                int wall = pickBit(walls, h(seed, x, y, z, 5));
                take(taken, x, y, z);
                out.add(new Placement(x, y, z, pick, wall, tier));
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
                out.add(new Placement(x, y, z, pick, 0, tier));
                return 1;
            }
        }
    }

    /** Ceiling cell between two walls (a doorway or a narrow hall): solid both sides on x or on z. */
    static boolean doorway(DressView v, int x, int y, int z) {
        return (v.solid(x - 1, y, z) && v.solid(x + 1, y, z)) || (v.solid(x, y, z - 1) && v.solid(x, y, z + 1));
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
