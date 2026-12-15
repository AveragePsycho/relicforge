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
        // 0. Halls (v3): big pieces where a room opens up, traps in room middles and doorways.
        features += halls(v, v0, sx, sy, sz, stage, seed, taken, out);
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
        // 5. Fringe (v3): open faces beside film on the same plane get the thinnest film (tier 0), so a patch thins into
        //    loose specks across the next block instead of stopping at a block edge (the model blends the corners).
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap film = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        for (Placement p : out) if (p.growth() == Growth.FILM) film.put(key(p.x(), p.y(), p.z()), p.data());
        it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap fringe = new it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap();
        int fringeCap = maxFilm / 2;
        for (Placement p : out) {
            if (p.growth() != Growth.FILM || p.tier() < 1) continue;
            for (int f = 0; f < 6; f++) {
                if ((p.data() & 1 << f) == 0) continue;
                int[] ax = FilmPattern.axes(f);
                for (int db = -1; db <= 1; db++) for (int da = -1; da <= 1; da++) {
                    if (da == 0 && db == 0) continue;
                    int[] c = {p.x(), p.y(), p.z()};
                    c[ax[0]] += da;
                    c[ax[1]] += db;
                    long k = key(c[0], c[1], c[2]);
                    if (film.containsKey(k) || taken.contains(k)) continue;
                    int have = fringe.get(k);
                    if ((have & 1 << f) != 0) continue;
                    if (!open(v, c[0], c[1], c[2]) || (sides(v, c[0], c[1], c[2]) & 1 << f) == 0) continue;
                    if (have == 0 && fringe.size() >= fringeCap) continue;
                    fringe.put(k, have | 1 << f);
                }
            }
        }
        for (var e : fringe.long2IntEntrySet()) {
            long k = e.getLongKey();
            out.add(new Placement(unX(k), unY(k), unZ(k), Growth.FILM, e.getIntValue(), 0));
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

    // ------------------------------------------------------------------------------------------ halls (v3)

    /**
     * Big pieces and traps (thread G v3, Jams V4 A). Candidates sit on a {@link DressRules#HALL_STEP}-block jittered
     * grid over every floor in the section; a candidate with clear floor round it and headroom over it may grow a
     * towering cap, a stipe pillar, lanterns over it or a cap stand, kept {@link DressRules#HALL_SPACING} apart. Room
     * middles may get a spore mine, a snare mat or a crier cap; doorways a tripstrand. More of all of it deeper in.
     * Returns the features placed.
     */
    static int halls(DressView v, DressView v0, int sx, int sy, int sz, int stage, long seed, LongOpenHashSet taken, List<Placement> out) {
        int placed = 0, big = 0, traps = 0;
        int maxBig = DressRules.MAX_HALL[stage], maxTraps = DressRules.MAX_TRAPS[stage];
        List<int[]> bigs = new ArrayList<>();
        int hs = DressRules.HALL_STEP;
        for (int i = 0; i < 16; i += hs) for (int k = 0; k < 16; k += hs) {
            int x = sx + i + (int) (h(seed, sx + i, 0, sz + k, 71) * hs), z = sz + k + (int) (h(seed, sx + i, 0, sz + k, 72) * hs);
            for (int y = sy; y < sy + 16; y++) {
                if (!open(v, x, y, z) || !v.solid(x, y - 1, z) || v.guarded(x, y - 1, z) || taken.contains(key(x, y, z))) continue;
                if (!clearFloor(v0, x, y, z, DressRules.HALL_CLEAR)) continue;
                int head = 0;
                while (head < DressRules.PILLAR_MAX + 1 && v0.air(x, y + head, z)) head++;
                double r = h(seed, x, y, z, 73);
                // a trap in the room's middle
                if (traps < maxTraps && r < DressRules.TRAP_RATE[stage]) {
                    double t = h(seed, x, y, z, 74);
                    Growth g = stage >= 2 && t < 0.3 ? Growth.CRIER_CAP : t < 0.65 ? Growth.SPORE_MINE : Growth.SNARE_MAT;
                    take(taken, x, y, z);
                    out.add(new Placement(x, y, z, g, 0, stage));
                    traps++;
                    placed++;
                    continue;
                }
                if (big >= maxBig || head < DressRules.HALL_HEADROOM || h(seed, x, y, z, 75) >= DressRules.HALL_KEEP[stage]) continue;
                if (tooClose(bigs, x, y, z)) continue;
                Placement p = bigPiece(v, v0, x, y, z, head, stage, seed, taken);
                if (p == null) continue;
                for (int[] c : cells(p)) take(taken, c[0], c[1], c[2]);
                if (p.growth() == Growth.TOWERING_CAP)   // nothing tall grows up into the cap's overhang
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 1; dy <= 2; dy++) take(taken, x + dx, y + dy, z + dz);
                out.add(p);
                bigs.add(new int[]{x, y, z});
                big++;
                placed++;
            }
        }
        // tripstrands across doorways: a floor cell walled on one axis, open both ways on the other, with room overhead
        for (int y = sy; y < sy + 16 && traps < maxTraps; y++) for (int x = sx; x < sx + 16 && traps < maxTraps; x++) for (int z = sz; z < sz + 16; z++) {
            if (traps >= maxTraps) break;
            if (h(seed, x, y, z, 76) >= DressRules.TRIP_RATE[stage] * 0.25) continue;   // most cells aren't doorways: test cheap first
            if (!open(v, x, y, z) || !v.solid(x, y - 1, z) || taken.contains(key(x, y, z)) || !v0.air(x, y + 1, z)) continue;
            int axis;
            if (v0.solid(x - 1, y, z) && v0.solid(x + 1, y, z) && v0.air(x, y, z - 1) && v0.air(x, y, z + 1)) axis = 0;
            else if (v0.solid(x, y, z - 1) && v0.solid(x, y, z + 1) && v0.air(x - 1, y, z) && v0.air(x + 1, y, z)) axis = 1;
            else continue;
            take(taken, x, y, z);
            out.add(new Placement(x, y, z, Growth.TRIPSTRAND, axis, stage));
            traps++;
            placed++;
        }
        return placed;
    }

    /** One big piece for a hall spot with {@code head} blocks of air over it, or null if nothing fits. */
    private static Placement bigPiece(DressView v, DressView v0, int x, int y, int z, int head, int stage, long seed, LongOpenHashSet taken) {
        int turn = (int) (h(seed, x, y, z, 77) * 4);
        double r = h(seed, x, y, z, 78);
        // a ceiling over it (not open air above a roofless yard) for pillars and lanterns
        boolean ceiling = head <= DressRules.PILLAR_MAX && v0.solid(x, y + head, z);
        // Turned: stands only; Rooted adds towering caps, pillars and lanterns; Fruiting mostly those
        double tower = stage >= 2 ? (stage >= 3 ? 0.40 : 0.28) : 0;
        double pillar = stage >= 2 && ceiling ? 0.20 : 0;
        double lantern = stage >= 2 && ceiling ? 0.22 : 0;
        if (r < tower && head >= 4 && capRoom(v0, x, y + 2, z) && allOpen(v, taken, x, y, z, 3)) {
            return new Placement(x, y, z, Growth.TOWERING_CAP, turn, stage);
        }
        r -= tower;
        if (r < pillar && head >= 2 && allOpen(v, taken, x, y, z, head)) {
            return new Placement(x, y, z, Growth.STIPE_PILLAR, head, stage);
        }
        r -= pillar;
        if (r < lantern) {
            int ly = y + head - 1;
            if (open(v, x, ly, z) && !taken.contains(key(x, ly, z))) return new Placement(x, ly, z, Growth.LANTERNS, turn, stage);
            return null;
        }
        if (allOpen(v, taken, x, y, z, 2)) return new Placement(x, y, z, Growth.CAP_STAND, turn, stage);
        return null;
    }

    /** Every cell of {@code n} up from (x, y, z) is open (in this section) and free. */
    private static boolean allOpen(DressView v, LongOpenHashSet taken, int x, int y, int z, int n) {
        for (int k = 0; k < n; k++) if (!open(v, x, y + k, z) || taken.contains(key(x, y + k, z))) return false;
        return true;
    }

    /** The square of floor {@code r} round (x, y, z) is all clear air over something to stand on. */
    static boolean clearFloor(DressView v0, int x, int y, int z, int r) {
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (!v0.air(x + dx, y, z + dz) || !v0.air(x + dx, y + 1, z + dz) || !v0.solid(x + dx, y - 1, z + dz)) return false;
        }
        return true;
    }

    /** Air for a towering cap's overhang: the 3x3 round its top block. */
    private static boolean capRoom(DressView v0, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!v0.air(x + dx, y, z + dz)) return false;
        return true;
    }

    private static boolean tooClose(List<int[]> bigs, int x, int y, int z) {
        for (int[] b : bigs) {
            if (Math.abs(b[0] - x) <= DressRules.HALL_SPACING && Math.abs(b[2] - z) <= DressRules.HALL_SPACING && Math.abs(b[1] - y) < 4) return true;
        }
        return false;
    }

    /** Every cell a placement fills (the first is its own spot). */
    public static int[][] cells(Placement p) {
        int x = p.x(), y = p.y(), z = p.z();
        return switch (p.growth()) {
            case STALK -> new int[][]{{x, y, z}, {x, y + 1, z}};
            case NEST -> p.data() == 0 ? new int[][]{{x, y, z}, {x + 1, y, z}} : new int[][]{{x, y, z}, {x, y, z + 1}};
            case TOWERING_CAP -> new int[][]{{x, y, z}, {x, y + 1, z}, {x, y + 2, z}};
            case CAP_STAND -> new int[][]{{x, y, z}, {x, y + 1, z}};
            case VEIL -> new int[][]{{x, y, z}, {x, y - 1, z}};
            case STIPE_PILLAR -> {
                int[][] c = new int[Math.max(1, p.data())][];
                for (int k = 0; k < c.length; k++) c[k] = new int[]{x, y + k, z};
                yield c;
            }
            default -> new int[][]{{x, y, z}};
        };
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
                        : ceil && !g.hall() && (DressRules.curtainsAnywhere(site) || doorway(v, x, y, z));
                case ANY -> false;
            };
            if ((g == Growth.STALK || g == Growth.CAP_STAND) && (!open(v, x, y + 1, z) || taken.contains(key(x, y + 1, z)))) ok = false;
            if (g == Growth.VEIL && (!open(v, x, y - 1, z) || taken.contains(key(x, y - 1, z)) || v.solid(x, y - 2, z))) ok = false;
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
            case CAP_STAND, VEIL -> {
                Placement p = new Placement(x, y, z, pick, (int) (h(seed, x, y, z, 6) * 4), tier);
                for (int[] c : cells(p)) take(taken, c[0], c[1], c[2]);
                out.add(p);
                return 1;
            }
            case MOUND -> {
                take(taken, x, y, z);
                out.add(new Placement(x, y, z, pick, (int) (h(seed, x, y, z, 6) * 4), tier));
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
