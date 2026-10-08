package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A copy of somewhere a player spends time (rf151), already put into the Backrooms' own materials: a box of
 * {@link Tile} codes, {@code sx} by {@code sy} by {@code sz}, its bottom layer the floor the room stood on.
 * The game side takes the snapshot and translates it (block states only: nothing in a chest is ever copied);
 * this side places it ({@link com.jams.relicforge.core.backrooms.pieces.MimicRoom}), gets it subtly wrong
 * ({@link #wrong}), makes sure you can get into it ({@link #opened}) and that nothing in it traps you
 * ({@link #sealed}). Immutable: every change makes a new one.
 *
 * <p>Walls and baseboards come with pattern 0; the room they're placed in repaints them.
 */
public final class Mimic {
    /** The biggest copy: the room you use, not the hill it's in. */
    public static final int MAX_X = 32, MAX_Y = 16, MAX_Z = 32;

    public final long id;
    /** Whose haunt it copies (a player's UUID, as text). */
    public final String owner;
    public final int sx, sy, sz;
    private final int[] tiles;

    public Mimic(long id, String owner, int sx, int sy, int sz, int[] tiles) {
        if (tiles.length != sx * sy * sz) throw new IllegalArgumentException("size " + sx + "x" + sy + "x" + sz + " but " + tiles.length + " tiles");
        this.id = id;
        this.owner = owner;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.tiles = tiles;
    }

    public int tile(int x, int y, int z) {
        return tiles[x + sx * (z + sz * y)];
    }

    /** The tiles, x fastest, then z, then y (for saving). A copy. */
    public int[] tiles() {
        return tiles.clone();
    }

    private Mimic with(int nx, int ny, int nz, int[] t) {
        return new Mimic(id, owner, nx, ny, nz, t);
    }

    // ---- what's wrong with it ----------------------------------------------------------------------

    /** The faults a copy can have. */
    public enum Fault { MIRRORED, TALLER, LONGER_X, LONGER_Z, TURNED, EXTRA_DOOR }

    /**
     * Two or three small faults, picked by {@code seed}: mirrored left to right, a block too tall, one wall a
     * block too long, the furniture (the bed, the table) turned round, an extra door that won't open.
     * Recognisable at a glance; wrong on a second look.
     */
    public Mimic wrong(long seed) {
        SeededRandom r = new SeededRandom(seed);
        List<Fault> faults = new ArrayList<>(List.of(Fault.values()));
        for (int i = faults.size() - 1; i > 0; i--) java.util.Collections.swap(faults, i, r.nextInt(i + 1));
        Mimic m = this;
        int n = 2 + (r.chance(0.4) ? 1 : 0);
        for (Fault f : faults.subList(0, n)) m = m.with(f, r);
        return m;
    }

    public Mimic with(Fault f, SeededRandom r) {
        return switch (f) {
            case MIRRORED -> mirrored();
            case TALLER -> sy < MAX_Y + 2 ? taller() : this;
            case LONGER_X -> sx < MAX_X + 2 ? longer(true) : this;
            case LONGER_Z -> sz < MAX_Z + 2 ? longer(false) : this;
            case TURNED -> turned();
            case EXTRA_DOOR -> extraDoor(r);
        };
    }

    /** Left and right swapped (x flipped), facings with it. */
    public Mimic mirrored() {
        int[] t = new int[tiles.length];
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++)
            t[(sx - 1 - x) + sx * (z + sz * y)] = mirror(tile(x, y, z));
        return with(sx, sy, sz, t);
    }

    /** A tile's facing swapped east for west. */
    static int mirror(int code) {
        int k = Tile.kind(code), v = Tile.variant(code);
        return switch (k) {
            case Tile.STAIR, Tile.STAIR_TOP -> Tile.of(k, swapEW(v));
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> Tile.of(k, (v & ~7) | swapEW(v & 7));
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER, Tile.DESK, Tile.CHAIR, Tile.MONITOR -> Tile.of(k, (v & ~3) | swapEW(v & 3));
            case Tile.PARTITION -> Tile.of(k, (v & ~10) | ((v & 2) != 0 ? 8 : 0) | ((v & 8) != 0 ? 2 : 0));
            default -> code;
        };
    }

    private static int swapEW(int d) {
        return d == Tile.E ? Tile.W : d == Tile.W ? Tile.E : d;
    }

    /** The emptiest layer above the floor doubled: the room a block too tall. */
    public Mimic taller() {
        int best = -1, most = -1;
        for (int y = 1; y < sy - 1; y++) {
            int open = 0;
            for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) if (Tile.kind(tile(x, y, z)) == Tile.AIR) open++;
            if (open > most) { most = open; best = y; }
        }
        if (best < 0) return this;
        int[] t = new int[sx * (sy + 1) * sz];
        for (int y = 0; y <= sy; y++) {
            int from = y <= best ? y : y - 1;
            for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
                int c = tile(x, from, z);
                // Stairs and lights don't stretch: the copy of the layer is plain.
                if (y == best + 1 && Tile.kind(c) != Tile.AIR && Tile.kind(c) != Tile.WATER && Tile.kind(c) != Tile.PARTITION) c = plain(c);
                t[x + sx * (z + sz * y)] = c;
            }
        }
        return with(sx, sy + 1, sz, t);
    }

    /** A middle slice doubled along x or z: one wall a block too long. */
    public Mimic longer(boolean alongX) {
        int nx = sx + (alongX ? 1 : 0), nz = sz + (alongX ? 0 : 1);
        int at = (alongX ? sx : sz) / 2;
        int[] t = new int[nx * sy * nz];
        for (int y = 0; y < sy; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int fx = alongX && x > at ? x - 1 : x, fz = !alongX && z > at ? z - 1 : z;
            int c = tile(fx, y, fz);
            if ((alongX ? x : z) == at + 1 && isFurniture(c)) c = Tile.AIR; // one desk, not two halves of one
            t[x + nx * (z + nz * y)] = c;
        }
        return with(nx, sy, nz, t);
    }

    /** The furniture turned round (the bed facing the wrong way). */
    public Mimic turned() {
        int[] t = tiles.clone();
        for (int i = 0; i < t.length; i++) {
            int k = Tile.kind(t[i]), v = Tile.variant(t[i]);
            if (k == Tile.DESK || k == Tile.CHAIR || k == Tile.MONITOR) t[i] = Tile.of(k, (v & ~3) | ((v & 3) ^ 2));
        }
        return with(sx, sy, sz, t);
    }

    /** A door in a wall, that doesn't open: there wasn't one there. */
    public Mimic extraDoor(SeededRandom r) {
        List<int[]> spots = new ArrayList<>();
        for (int y = 1; y + 1 < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            if (!wallish(tile(x, y, z)) || !wallish(tile(x, y + 1, z))) continue;
            for (int d = 0; d < 4; d++) {
                int fx = x + DX[d], fz = z + DZ[d];
                if (fx < 0 || fz < 0 || fx >= sx || fz >= sz) continue;
                if (Tile.kind(tile(fx, y, fz)) == Tile.AIR && Tile.kind(tile(fx, y + 1, fz)) == Tile.AIR && !Tile.open(tile(fx, y - 1, fz)))
                    spots.add(new int[] {x, y, z, d});
            }
        }
        if (spots.isEmpty()) return this;
        int[] s = spots.get(r.nextInt(spots.size()));
        int[] t = tiles.clone();
        t[s[0] + sx * (s[2] + sz * s[1])] = Tile.door(false, s[3], false, 0, false);
        t[s[0] + sx * (s[2] + sz * (s[1] + 1))] = Tile.door(true, s[3], false, 0, false);
        return with(sx, sy, sz, t);
    }

    static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0}; // N, E, S, W

    private static boolean wallish(int code) {
        int k = Tile.kind(code);
        return k == Tile.WALL || k == Tile.BASEBOARD;
    }

    private static boolean isFurniture(int code) {
        int k = Tile.kind(code);
        return k == Tile.DESK || k == Tile.CHAIR || k == Tile.MONITOR;
    }

    /** Lights, stairs and doors become plain wall (for copied layers and filled gaps). */
    private static int plain(int code) {
        int k = Tile.kind(code);
        return switch (k) {
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> Tile.CEILING;
            case Tile.STAIR, Tile.STAIR_TOP, Tile.DOOR_LOWER, Tile.DOOR_UPPER -> Tile.of(Tile.WALL, 0);
            default -> code;
        };
    }

    // ---- making it safe ----------------------------------------------------------------------------

    /**
     * A way in: if nothing inside can be walked to from the floor outside, a two-high doorway is cut in the
     * side nearest a standing spot just inside it (nearest the middle of that side, if several).
     */
    public Mimic opened() {
        Walker w = new Walker(this, MAX_Y + 4);
        if (w.anyInsideReachable()) return this;
        int[] best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int d = 0; d < 4; d++) {
            int len = d % 2 == 0 ? sx : sz;
            for (int i = 1; i < len - 1; i++) {
                int x = d == 1 ? sx - 1 : d == 3 ? 0 : i, z = d == 0 ? 0 : d == 2 ? sz - 1 : i;
                int ix = x - DX[d], iz = z - DZ[d];
                if (ix < 0 || iz < 0 || ix >= sx || iz >= sz) continue;
                // Only at floor level: the door opens onto the floor outside.
                if (!w.stand(ix, 1, iz)) continue;
                int score = Math.abs(i - len / 2);
                if (score < bestScore) { bestScore = score; best = new int[] {x, z}; }
            }
        }
        if (best == null) return this;
        int[] t = tiles.clone();
        t[best[0] + sx * best[1]] = Tile.CARPET;
        for (int y = 1; y <= 2 && y < sy; y++) t[best[0] + sx * (best[1] + sz * y)] = Tile.AIR;
        return with(sx, sy, sz, t);
    }

    /**
     * Nowhere you can get to that you can't get back from: a pit or a ledge you could drop into and never climb
     * out of has its floor raised a block at a time (and, failing that, is filled) until you can.
     */
    public Mimic sealed() {
        int[] t = tiles.clone();
        for (int round = 0; round < 96; round++) {
            Mimic m = with(sx, sy, sz, t);
            Walker w = new Walker(m, MAX_Y + 4);
            List<int[]> trapped = w.trapped();
            if (trapped.isEmpty()) return m;
            for (int[] p : trapped) {
                int i = p[0] + sx * (p[2] + sz * p[1]);
                t[i] = round < 64 ? Tile.CARPET : Tile.of(Tile.WALL, 0);
                if (round >= 64 && p[1] + 1 < sy) t[i + sx * sz] = Tile.of(Tile.WALL, 0);
            }
        }
        return with(sx, sy, sz, t);
    }

    /**
     * Walking in and around the copy as it stands in its room: outside the box is the room's floor (y 0) and open
     * air up to {@code height}. The same moves as the tests' walker: a step up of one, any drop.
     */
    static final class Walker {
        final Mimic m;
        final int h;
        /** The domain: the box and a ring a block wide round it. */
        final int x0 = -1, z0 = -1, nx, nz;

        Walker(Mimic m, int height) {
            this.m = m;
            this.h = Math.max(height, m.sy + 2);
            nx = m.sx + 2;
            nz = m.sz + 2;
        }

        boolean open(int x, int y, int z) {
            if (y < 0 || y >= h) return false;
            if (x < 0 || z < 0 || x >= m.sx || z >= m.sz || y >= m.sy) return y > 0;
            return Tile.open(m.tile(x, y, z));
        }

        boolean stand(int x, int y, int z) {
            return open(x, y, z) && open(x, y + 1, z) && !open(x, y - 1, z);
        }

        boolean inDomain(int x, int z) {
            return x >= x0 && z >= z0 && x < x0 + nx && z < z0 + nz;
        }

        boolean outside(int x, int z) {
            return x < 0 || z < 0 || x >= m.sx || z >= m.sz;
        }

        int idx(int x, int y, int z) {
            return (x - x0) + nx * ((z - z0) + nz * y);
        }

        int step(int x, int y, int z, int dx, int dz) {
            int px = x + dx, pz = z + dz, py;
            if (!inDomain(px, pz)) return -1;
            if (stand(px, y, pz)) py = y;
            else if (stand(px, y + 1, pz) && open(x, y + 2, z)) py = y + 1;
            else if (open(px, y, pz) && open(px, y + 1, pz)) {
                py = y;
                while (py > 0 && open(px, py - 1, pz)) py--;
                if (!stand(px, py, pz)) return -1;
            } else return -1;
            return idx(px, py, pz);
        }

        int[] at(int i) {
            int x = x0 + i % nx, z = z0 + (i / nx) % nz, y = i / (nx * nz);
            return new int[] {x, y, z};
        }

        /** Forward reach from the ring's floor; and the spots that can get back to it. */
        java.util.BitSet[] reach() {
            int size = nx * nz * h;
            java.util.BitSet fwd = new java.util.BitSet(size), back = new java.util.BitSet(size);
            List<int[]> edges = new ArrayList<>();
            int[] queue = new int[size];
            int head = 0, tail = 0;
            for (int z = z0; z < z0 + nz; z++) for (int x = x0; x < x0 + nx; x++)
                if (outside(x, z) && stand(x, 1, z)) { fwd.set(idx(x, 1, z)); queue[tail++] = idx(x, 1, z); }
            int start = tail;
            while (head < tail) {
                int i = queue[head++];
                int[] p = at(i);
                for (int d = 0; d < 4; d++) {
                    int j = step(p[0], p[1], p[2], DX[d], DZ[d]);
                    if (j < 0) continue;
                    edges.add(new int[] {i, j});
                    if (!fwd.get(j)) { fwd.set(j); queue[tail++] = j; }
                }
            }
            java.util.Map<Integer, List<Integer>> rev = new java.util.HashMap<>();
            for (int[] e : edges) rev.computeIfAbsent(e[1], k -> new ArrayList<>()).add(e[0]);
            head = 0;
            tail = 0;
            for (int k = 0; k < start; k++) { back.set(queue[k]); }
            for (int i = fwd.nextSetBit(0); i >= 0; i = fwd.nextSetBit(i + 1)) {
                int[] p = at(i);
                if (outside(p[0], p[2]) && p[1] == 1) { back.set(i); queue[tail++] = i; }
            }
            while (head < tail) for (int p : rev.getOrDefault(queue[head++], List.of())) if (!back.get(p)) { back.set(p); queue[tail++] = p; }
            return new java.util.BitSet[] {fwd, back};
        }

        boolean anyInsideReachable() {
            java.util.BitSet fwd = reach()[0];
            for (int i = fwd.nextSetBit(0); i >= 0; i = fwd.nextSetBit(i + 1)) {
                int[] p = at(i);
                if (!outside(p[0], p[2]) && p[1] < m.sy) return true;
            }
            return false;
        }

        /** Spots inside the box you can reach but not leave. */
        List<int[]> trapped() {
            java.util.BitSet[] r = reach();
            java.util.BitSet t = (java.util.BitSet) r[0].clone();
            t.andNot(r[1]);
            List<int[]> out = new ArrayList<>();
            for (int i = t.nextSetBit(0); i >= 0; i = t.nextSetBit(i + 1)) {
                int[] p = at(i);
                if (!outside(p[0], p[2]) && p[1] < m.sy) out.add(p);
            }
            return out;
        }
    }
}
