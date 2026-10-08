package com.jams.relicforge.core.realm;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What grows back where a fold took the ground (rf153), the pure half. Not a copy of what was there: new
 * ground from somewhere far off in the same world, picked so its surface meets the hole's rim. Now and then
 * (mostly after Fabled and Mythic folds) the Backrooms seep in instead: the ground that was there grows back
 * made of wallpaper, damp carpet and ceiling tiles, a little wrong, with a door in it that isn't locked.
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

    /** What a cell held: open (air, grass, flowers: nothing to stand in), solid, or water. */
    public static final byte OPEN = 0, SOLID = 1, WET = 2;

    /** How a seep's copy of the ground is wrong. */
    public enum Fault { MIRRORED_X, MIRRORED_Z, HEAVED, SUNK, SLIPPED_X, SLIPPED_Z }

    /**
     * The Backrooms seeping in (rf156b): the ground that was taken grows back as itself, made of the Backrooms,
     * and a little wrong. {@code was} is what each cell of a box (sx × sy × sz, indexed {@code x + sx*(z + sz*y)})
     * held before the fold; {@code in} marks the taken cells (keep a ring of the world round them in the box,
     * so the copy knows where it meets the air). Two faults move the copy (mirrored, heaved up or sunk a block,
     * slipped a block sideways); then every solid block becomes what the Backrooms would make of it: damp carpet
     * where there's open air above it, ceiling and panels where there's air under it, wallpaper where it faces
     * the air, plain wall inside. One spot of open air two blocks tall on its ground, facing more open air with
     * ground under it (backed by wall, if any spot is), becomes a door that isn't locked. Tile codes per cell, {@link #OUTSIDE} where nothing was taken; null if there's
     * no such spot.
     */
    public static int[] seep(byte[] was, boolean[] in, int sx, int sy, int sz, long seed) {
        int x0 = sx, z0 = sz, y0 = sy, x1 = -1, z1 = -1, y1 = -1;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            if (!in[x + sx * (z + sz * y)]) continue;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
            z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        if (x1 < 0) return null;
        List<Fault> faults = faults(seed);
        // The copy: each taken cell takes what was at its source, with the faults run backwards.
        byte[] now = was.clone();
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            int i = x + sx * (z + sz * y);
            if (!in[i]) continue;
            int fx = x, fy = y, fz = z;
            for (Fault f : faults) {
                switch (f) {
                    case MIRRORED_X -> fx = x0 + x1 - fx;
                    case MIRRORED_Z -> fz = z0 + z1 - fz;
                    case HEAVED -> fy--;
                    case SUNK -> fy++;
                    case SLIPPED_X -> fx--;
                    case SLIPPED_Z -> fz--;
                }
            }
            now[i] = fx < 0 || fy < 0 || fz < 0 || fx >= sx || fy >= sy || fz >= sz ? OPEN : was[fx + sx * (fz + sz * fy)];
        }
        int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        int[] out = new int[now.length];
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            int i = x + sx * (z + sz * y);
            if (!in[i]) { out[i] = OUTSIDE; continue; }
            if (now[i] == OPEN) { out[i] = Tile.AIR; continue; }
            if (now[i] == WET) { out[i] = Tile.of(Tile.WATER, 0); continue; }
            if (at(now, sx, sy, sz, x, y + 1, z) != SOLID) {
                out[i] = Tile.of(Tile.CARPET, Math.floorMod(x * 7 + z * 13 + (int) seed, 9) == 0 ? Tile.DAMP : 0);
            } else if (at(now, sx, sy, sz, x, y - 1, z) == OPEN) {
                out[i] = Math.floorMod(x - cx, 4) == 0 && Math.floorMod(z - cz, 4) == 0 ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
            } else {
                int side = -1;
                for (int d = 0; d < 4 && side < 0; d++) if (at(now, sx, sy, sz, x + DX[d], y, z + DZ[d]) == OPEN) side = d;
                if (side < 0) {
                    out[i] = Tile.of(Tile.WALL, 0); // buried: just fill
                } else {
                    boolean floor = at(now, sx, sy, sz, x + DX[side], y - 1, z + DZ[side]) == SOLID;
                    out[i] = Tile.wall(floor ? Tile.BASEBOARD : Tile.WALL, 0, Tile.PLAIN, side == Tile.E || side == Tile.W);
                }
            }
        }
        // The door: a spot two blocks of open air tall on the copy's ground, facing more of the same (somewhere to
        // stand in front of it). One with wall at its back if there is one, so it sits in a wall.
        List<int[]> spots = new ArrayList<>(), backed = new ArrayList<>();
        for (int y = 1; y + 1 < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            int lo = x + sx * (z + sz * y), hi = x + sx * (z + sz * (y + 1));
            if (!in[lo] || !in[hi] || out[lo] != Tile.AIR || out[hi] != Tile.AIR || at(now, sx, sy, sz, x, y - 1, z) != SOLID) continue;
            for (int d = 0; d < 4; d++) {
                int fx = x + DX[d], fz = z + DZ[d], bx = x - DX[d], bz = z - DZ[d];
                if (at(now, sx, sy, sz, fx, y, fz) != OPEN || at(now, sx, sy, sz, fx, y + 1, fz) != OPEN
                        || at(now, sx, sy, sz, fx, y - 1, fz) != SOLID) continue;
                int[] spot = {lo, hi, d};
                spots.add(spot);
                if (at(now, sx, sy, sz, bx, y, bz) == SOLID && at(now, sx, sy, sz, bx, y + 1, bz) == SOLID) backed.add(spot);
            }
        }
        if (!backed.isEmpty()) spots = backed;
        if (spots.isEmpty()) return null;
        int[] s = spots.get(new SeededRandom(Seeds.combine(seed, 77)).nextInt(spots.size()));
        out[s[0]] = Tile.door(false, s[2], 2, Tile.STYLE_OFFICE);
        out[s[1]] = Tile.door(true, s[2], 2, Tile.STYLE_OFFICE);
        return out;
    }

    /** The two faults (never two that undo each other) a seep's copy has. */
    public static List<Fault> faults(long seed) {
        SeededRandom r = new SeededRandom(seed);
        List<Fault> all = new ArrayList<>(List.of(Fault.values()));
        Fault a = all.remove(r.nextInt(all.size()));
        if (a == Fault.HEAVED || a == Fault.SUNK) all.removeIf(f -> f == Fault.HEAVED || f == Fault.SUNK);
        return List.of(a, all.get(r.nextInt(all.size())));
    }

    static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0}; // N, E, S, W

    /** What's in a cell of the copy; outside the box, open air. */
    private static byte at(byte[] b, int sx, int sy, int sz, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz ? b[x + sx * (z + sz * y)] : OPEN;
    }

    private static boolean isWall(int code) {
        int k = Tile.kind(code);
        return k == Tile.WALL || k == Tile.BASEBOARD;
    }
}
