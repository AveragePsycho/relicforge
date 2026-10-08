package com.jams.relicforge.core.realm;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What grows back where a fold took the ground (rf153), the pure half. Not a copy of what was there: new
 * ground from somewhere far off in the same world, picked so its surface meets the hole's rim. Now and then
 * (mostly after Fabled and Mythic folds) the Backrooms seep in instead: a scrap of wallpaper and damp carpet
 * in the hillside, open on one side, with a door on the other that isn't locked.
 */
public final class FreshGround {
    private FreshGround() {}

    /** How far off a donor is sought (blocks), how many are tried, and the most the ground may be raised or sunk. */
    public static final int NEAR = 1024, FAR = 6144, TRIES = 6, MAX_SHIFT = 12;
    /** How long a seep lasts before the world grows over it (three days). */
    public static final long SEEP_TICKS = 72000;

    /** Donor offsets for a fold, whole chunks apart so the copied ground keeps its place in its chunk. */
    public static int[][] donors(long seed) {
        SeededRandom r = new SeededRandom(seed);
        int[][] out = new int[TRIES][];
        for (int i = 0; i < TRIES; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble(NEAR, FAR);
            out[i] = new int[] {(int) Math.round(Math.cos(a) * d / 16) * 16, (int) Math.round(Math.sin(a) * d / 16) * 16};
        }
        return out;
    }

    /** The columns just outside a box (x0..x1, z0..z1), as {x, z} pairs: the rim the new ground has to meet. */
    public static List<int[]> rim(int x0, int z0, int x1, int z1) {
        List<int[]> out = new ArrayList<>();
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            out.add(new int[] {x, z0 - 1});
            out.add(new int[] {x, z1 + 1});
        }
        for (int z = z0; z <= z1; z++) {
            out.add(new int[] {x0 - 1, z});
            out.add(new int[] {x1 + 1, z});
        }
        return out;
    }

    /** How a donor fits: raise its ground by {@code dy}, and it's still off by {@code score} blocks on average (plus a little for the shift). */
    public record Match(int dy, double score) {}

    /** Surface heights at the rim, here and at the donor (same order). */
    public static Match match(int[] here, int[] there) {
        int n = Math.min(here.length, there.length);
        if (n == 0) return new Match(0, 0);
        int[] d = new int[n];
        for (int i = 0; i < n; i++) d[i] = here[i] - there[i];
        int[] sorted = d.clone();
        Arrays.sort(sorted);
        int dy = Math.max(-MAX_SHIFT, Math.min(MAX_SHIFT, sorted[n / 2]));
        double err = 0;
        for (int v : d) err += Math.abs(v - dy);
        return new Match(dy, err / n + 0.15 * Math.abs(dy));
    }

    /** The best fit of several (lowest score); -1 for none. */
    public static int best(Match[] matches) {
        int best = -1;
        for (int i = 0; i < matches.length; i++) {
            if (matches[i] != null && (best < 0 || matches[i].score() < matches[best].score())) best = i;
        }
        return best;
    }

    // ---- Backrooms seepage ------------------------------------------------------------------------------

    /** The chance a fold's ground grows back as a scrap of the Backrooms: rare, mostly Fabled and Mythic. */
    public static double seepChance(Rarity rarity) {
        return switch (rarity) {
            case COMMON -> 0.003;
            case UNCOMMON -> 0.006;
            case RARE -> 0.01;
            case FABLED -> 0.05;
            case MYTHIC -> 0.08;
        };
    }

    /** Not part of the seep: leave the world as it grows back there. */
    public static final int OUTSIDE = -1;

    /**
     * A scrap of the Backrooms filling the taken positions {@code in} (a box sx × sy × sz, indexed
     * {@code x + sx*(z + sz*y)}): carpet on each column's lowest block, ceiling on its highest, wallpaper where
     * it meets the world, air inside. One side has a doorway out into the world; across from it, a door that
     * leads in (a passage). Tile codes per position, {@link #OUTSIDE} where nothing was taken; null if the
     * space is too small to stand in (or has no wall for a door).
     */
    public static int[] seep(boolean[] in, int sx, int sy, int sz, long seed) {
        int[] floor = new int[sx * sz], top = new int[sx * sz];
        Arrays.fill(floor, -1);
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                for (int y = 0; y < sy; y++) {
                    if (!in[x + sx * (z + sz * y)]) continue;
                    if (floor[x + sx * z] < 0) floor[x + sx * z] = y;
                    top[x + sx * z] = y;
                }
            }
        }
        int cx = sx / 2, cz = sz / 2;
        int[] out = new int[in.length];
        int room = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int i = x + sx * (z + sz * y);
                    if (!in[i]) { out[i] = OUTSIDE; continue; }
                    int f = floor[x + sx * z], t = top[x + sx * z];
                    boolean openX = has(in, sx, sy, sz, x - 1, y, z) && has(in, sx, sy, sz, x + 1, y, z);
                    boolean openZ = has(in, sx, sy, sz, x, y, z - 1) && has(in, sx, sy, sz, x, y, z + 1);
                    if (y == f) out[i] = Tile.of(Tile.CARPET, Math.floorMod(x * 7 + z * 13 + (int) seed, 9) == 0 ? Tile.DAMP : 0);
                    else if (y == t) out[i] = Math.floorMod(x - cx, 4) == 0 && Math.floorMod(z - cz, 4) == 0
                            ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
                    else if (!openX || !openZ) out[i] = Tile.wall(y == f + 1 ? Tile.BASEBOARD : Tile.WALL, 0, Tile.PLAIN, !openX);
                    else {
                        out[i] = Tile.AIR;
                        room++;
                    }
                }
            }
        }
        if (room < 4) return null;
        // The doorway out on one side, the door in on the other.
        SeededRandom r = new SeededRandom(seed);
        int side = r.nextInt(4);
        if (!cut(out, in, floor, sx, sy, sz, side, false) && !cut(out, in, floor, sx, sy, sz, side = (side + 1) % 4, false)) return null;
        if (!cut(out, in, floor, sx, sy, sz, (side + 2) % 4, true)) return null;
        return out;
    }

    private static boolean has(boolean[] in, int sx, int sy, int sz, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz && in[x + sx * (z + sz * y)];
    }

    /**
     * On {@code side} (N, E, S or W), the wall column nearest the middle of that side with room behind it:
     * cut a doorway through it, or set a door in it (facing in). Returns false if there's no such column.
     */
    private static boolean cut(int[] out, boolean[] in, int[] floor, int sx, int sy, int sz, int side, boolean door) {
        boolean alongX = side == Tile.N || side == Tile.S;
        int len = alongX ? sx : sz, mid = len / 2;
        for (int k = 0; k < len; k++) {
            int a = mid + ((k & 1) == 0 ? k / 2 : -(k / 2 + 1));
            if (a < 0 || a >= len) continue;
            // Walk in from that side to the first taken column.
            int span = alongX ? sz : sx;
            for (int b = 0; b < span; b++) {
                int depth = side == Tile.N || side == Tile.W ? b : span - 1 - b;
                int x = alongX ? a : depth, z = alongX ? depth : a;
                int f = floor[x + sx * z];
                if (f < 0) continue;
                int ix = x + (side == Tile.W ? 1 : side == Tile.E ? -1 : 0), iz = z + (side == Tile.N ? 1 : side == Tile.S ? -1 : 0);
                if (f + 2 >= sy) break;
                int lo = x + sx * (z + sz * (f + 1)), hi = x + sx * (z + sz * (f + 2));
                if (!isWall(out[lo]) || !isWall(out[hi]) || !has(in, sx, sy, sz, ix, f + 1, iz) || !has(in, sx, sy, sz, ix, f + 2, iz)) break;
                if (out[ix + sx * (iz + sz * (f + 1))] != Tile.AIR || out[ix + sx * (iz + sz * (f + 2))] != Tile.AIR) break;
                if (door) {
                    int facing = (side + 2) % 4;
                    out[lo] = Tile.door(false, facing, 2, Tile.STYLE_OFFICE);
                    out[hi] = Tile.door(true, facing, 2, Tile.STYLE_OFFICE);
                } else {
                    out[lo] = Tile.AIR;
                    out[hi] = Tile.AIR;
                }
                return true;
            }
        }
        return false;
    }

    private static boolean isWall(int code) {
        int k = Tile.kind(code);
        return k == Tile.WALL || k == Tile.BASEBOARD;
    }
}
