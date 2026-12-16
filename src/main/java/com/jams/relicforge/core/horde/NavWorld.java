package com.jams.relicforge.core.horde;

import java.util.ArrayList;
import java.util.List;

/**
 * The horde's walkable graph over the chunks near players (design brief B, "flow tier"): nodes are spots a body can
 * stand (solid below, two clear above); links join a spot to each of the 8 neighbouring columns by a step up of at
 * most one, a level walk, a drop of any height, or a <em>climb</em> of 2 to {@link #MAX_CLIMB} blocks that only a
 * crowd pile can open. Diagonals need both side columns walkable (no corner cutting).
 *
 * <p>A node is named by an int handle {@code slot << 15 | index}; handles stay valid until their chunk is rebuilt or
 * dropped (chunk {@link NavChunk#version} tells).
 */
public final class NavWorld {
    public static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
    public static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};
    /** Highest wall a pile can carry a crowd over. */
    public static final int MAX_CLIMB = 6;
    /** Deepest drop followed as a link (deeper ones are still fallen, just not planned through). */
    public static final int MAX_DROP = 48;
    static final int IDX_BITS = 15, IDX_MASK = (1 << IDX_BITS) - 1;

    final HordeTerrain terrain;
    private final LongIntMap bySlot = new LongIntMap(256);
    NavChunk[] slots = new NavChunk[64];
    private final List<Integer> free = new ArrayList<>();
    private int nextSlot;
    private final java.util.LinkedHashSet<Long> dirty = new java.util.LinkedHashSet<>();
    /** Chunk rebuilds since start (for the benchmark / test yard readout). */
    public long rebuilds;

    public NavWorld(HordeTerrain terrain) {
        this.terrain = terrain;
    }

    public static long key(int cx, int cz) {
        return (long) cx << 32 | (cz & 0xffffffffL);
    }

    /** The terrain this nav reads (the offline sim draws it). */
    public HordeTerrain terrainView() {
        return terrain;
    }

    public boolean has(int cx, int cz) {
        return bySlot.get(key(cx, cz)) >= 0;
    }

    public int chunks() {
        return bySlot.size();
    }

    NavChunk chunk(int cx, int cz) {
        int s = bySlot.get(key(cx, cz));
        return s < 0 ? null : slots[s];
    }

    NavChunk chunkOf(int handle) {
        return slots[handle >>> IDX_BITS];
    }

    /** Every built chunk key (for the manager's keep/drop sweep). */
    public long[] keys() {
        long[] out = new long[bySlot.size()];
        int[] i = {0};
        bySlot.forEach(k -> out[i[0]++] = k);
        return out;
    }

    // ---------------------------------------------------------------- building

    private int versions;

    /** Builds (or rebuilds) one chunk's nav from the terrain and links it to its built neighbours. */
    public void build(int cx, int cz) {
        long k = key(cx, cz);
        dirty.remove(k);
        int s = bySlot.get(k);
        NavChunk c;
        if (s < 0) {
            s = free.isEmpty() ? nextSlot++ : free.remove(free.size() - 1);
            if (s >= slots.length) slots = java.util.Arrays.copyOf(slots, slots.length * 2);
            if (s >= 1 << (31 - IDX_BITS)) throw new IllegalStateException("too many nav chunks");
            c = new NavChunk(cx, cz);
            c.slot = s;
            slots[s] = c;
            bySlot.put(k, s);
        } else {
            c = slots[s];
        }
        fillNodes(c);
        // Versions are unique across the world, so a slot reused by another chunk never matches an old version.
        c.version = ++versions;
        rebuilds++;
        for (int d = 0; d < 8; d++) {
            NavChunk n = chunk(cx + DX[d], cz + DZ[d]);
            c.nb[d] = n;
            if (n != null) n.nb[(d + 4) & 7] = c;
        }
        resolveLinks(c, false);
        for (int d = 0; d < 8; d++) {
            NavChunk n = c.nb[d];
            if (n != null) resolveLinks(n, true);
        }
    }

    /** Drops a chunk (out of range or unloaded); neighbours' links into it go unresolved. */
    public void remove(int cx, int cz) {
        long k = key(cx, cz);
        dirty.remove(k);
        int s = bySlot.get(k);
        if (s < 0) return;
        bySlot.remove(k);
        NavChunk gone = slots[s];
        gone.version = ++versions;
        slots[s] = null;
        free.add(s);
        for (int d = 0; d < 8; d++) {
            NavChunk n = gone.nb[d];
            gone.nb[d] = null;
            if (n == null) continue;
            n.nb[(d + 4) & 7] = null;
            resolveLinks(n, true);
        }
    }

    /** A block changed: its chunk (and the neighbour whose border links look into it) rebuild on the next budget. */
    public void blockChanged(int x, int y, int z) {
        int cx = x >> 4, cz = z >> 4;
        if (has(cx, cz)) dirty.add(key(cx, cz));
        int lx = x & 15, lz = z & 15;
        for (int dx = lx == 0 ? -1 : 0; dx <= (lx == 15 ? 1 : 0); dx++)
            for (int dz = lz == 0 ? -1 : 0; dz <= (lz == 15 ? 1 : 0); dz++)
                if ((dx != 0 || dz != 0) && has(cx + dx, cz + dz)) dirty.add(key(cx + dx, cz + dz));
    }

    /** Rebuilds up to {@code max} dirty chunks; returns how many are still waiting. */
    public int rebuildDirty(int max) {
        var it = dirty.iterator();
        int done = 0;
        while (it.hasNext() && done < max) {
            long k = it.next();
            it.remove();
            int cx = (int) (k >> 32), cz = (int) k;
            if (has(cx, cz)) { build(cx, cz); done++; }
        }
        return dirty.size();
    }

    public int dirtyCount() {
        return dirty.size();
    }

    private boolean stand(int x, int y, int z) {
        return terrain.solid(x, y - 1, z) && !terrain.solid(x, y, z) && !terrain.solid(x, y + 1, z);
    }

    private void fillNodes(NavChunk c) {
        int y0 = terrain.minY() + 1, y1 = terrain.maxY();
        int[] ys = new int[1024];
        int n = 0;
        int bx = c.cx << 4, bz = c.cz << 4;
        for (int col = 0; col < 256; col++) {
            c.colStart[col] = n;
            int x = bx + (col & 15), z = bz + (col >> 4);
            boolean below = terrain.solid(x, y0 - 1, z), here = terrain.solid(x, y0, z);
            for (int yy = y0; yy <= y1; yy++) {
                boolean above = terrain.solid(x, yy + 1, z);
                if (below && !here && !above) {
                    if (n == ys.length) ys = java.util.Arrays.copyOf(ys, n * 2);
                    if (n <= IDX_MASK) ys[n++] = yy;
                }
                below = here;
                here = above;
            }
        }
        c.colStart[256] = n;
        c.y = java.util.Arrays.copyOf(ys, n);
        c.col = new short[n];
        for (int col = 0; col < 256; col++)
            for (int i = c.colStart[col]; i < c.colStart[col + 1]; i++) c.col[i] = (short) col;
        c.linkDy = new short[n * 8];
        c.linkNode = new int[n * 8];
        c.count = new int[n];
        c.pile = new float[n];
        c.edge = new byte[n];
        for (int col = 0; col < 256; col++) {
            int x = bx + (col & 15), z = bz + (col >> 4);
            for (int i = c.colStart[col]; i < c.colStart[col + 1]; i++) {
                int yy = c.y[i];
                for (int d = 0; d < 8; d += 2) c.linkDy[i * 8 + d] = linkDy(x, yy, z, d);
                for (int d = 1; d < 8; d += 2) {
                    short a = c.linkDy[i * 8 + d - 1], b = c.linkDy[i * 8 + (d + 1) % 8];
                    c.linkDy[i * 8 + d] = a != NavChunk.NO_LINK && b != NavChunk.NO_LINK && a <= 1 && b <= 1
                            ? diagDy(x, yy, z, d) : NavChunk.NO_LINK;
                }
                for (int d = 0; d < 8; d += 2) {
                    short dy = c.linkDy[i * 8 + d];
                    if (dy == NavChunk.NO_LINK || dy >= 2) c.edge[i] = 1;
                }
            }
        }
    }

    /** The step from a stand at (x,y,z) into the column in direction d (orthogonal), from the terrain. */
    private short linkDy(int x, int y, int z, int d) {
        int nx = x + DX[d], nz = z + DZ[d];
        // Level or a step up of one.
        if (stand(nx, y, nz)) return 0;
        if (stand(nx, y + 1, nz) && !terrain.solid(x, y + 2, z)) return 1;
        if (!terrain.solid(nx, y, nz) && !terrain.solid(nx, y + 1, nz)) {
            // Open: walk off and fall to the first footing below.
            for (int yy = y - 1; yy >= Math.max(terrain.minY() + 1, y - MAX_DROP); yy--) {
                if (terrain.solid(nx, yy, nz)) break;
                if (stand(nx, yy, nz)) return (short) (yy - y);
            }
            return NavChunk.NO_LINK;
        }
        // A wall: climbable by a pile if there's a stand on it within reach and our column is open to that height.
        for (int yy = y + 2; yy <= y + MAX_CLIMB; yy++) {
            if (terrain.solid(x, yy, z) || terrain.solid(x, yy + 1, z)) return NavChunk.NO_LINK;
            if (stand(nx, yy, nz)) return (short) (yy - y);
        }
        return NavChunk.NO_LINK;
    }

    private short diagDy(int x, int y, int z, int d) {
        int nx = x + DX[d], nz = z + DZ[d];
        // Both side columns must be clear at body height, or the body would clip the corner.
        if (terrain.solid(x + DX[d], y, z) || terrain.solid(x + DX[d], y + 1, z)) return NavChunk.NO_LINK;
        if (terrain.solid(x, y, z + DZ[d]) || terrain.solid(x, y + 1, z + DZ[d])) return NavChunk.NO_LINK;
        if (stand(nx, y, nz)) return 0;
        if (stand(nx, y + 1, nz) && !terrain.solid(x, y + 2, z)) return 1;
        if (stand(nx, y - 1, nz) && !terrain.solid(nx, y, nz) && !terrain.solid(nx, y + 1, nz)) return -1;
        return NavChunk.NO_LINK;
    }

    /** Fills linkNode from linkDy (all nodes, or only the border columns when a neighbour came or went). */
    private void resolveLinks(NavChunk c, boolean borderOnly) {
        int bx = c.cx << 4, bz = c.cz << 4;
        for (int col = 0; col < 256; col++) {
            int lx = col & 15, lz = col >> 4;
            if (borderOnly && lx != 0 && lx != 15 && lz != 0 && lz != 15) continue;
            for (int i = c.colStart[col]; i < c.colStart[col + 1]; i++) {
                for (int d = 0; d < 8; d++) {
                    short dy = c.linkDy[i * 8 + d];
                    c.linkNode[i * 8 + d] = dy == NavChunk.NO_LINK ? -1
                            : find(bx + lx + DX[d], c.y[i] + dy, bz + lz + DZ[d]);
                }
            }
        }
    }

    /** The node standing exactly at (x,y,z), or -1. */
    public int find(int x, int y, int z) {
        NavChunk c = chunk(x >> 4, z >> 4);
        if (c == null) return -1;
        int col = (z & 15) << 4 | (x & 15);
        for (int i = c.colStart[col]; i < c.colStart[col + 1]; i++) {
            if (c.y[i] == y) return c.slot << IDX_BITS | i;
            if (c.y[i] > y) break;
        }
        return -1;
    }

    /** The node a body with feet at height fy in column (x,z) stands over: the highest stand at or below fy + 0.5. */
    public int nodeAt(int x, double fy, int z) {
        NavChunk c = chunk(x >> 4, z >> 4);
        if (c == null) return -1;
        int col = (z & 15) << 4 | (x & 15);
        int best = -1;
        for (int i = c.colStart[col]; i < c.colStart[col + 1]; i++) {
            if (c.y[i] <= fy + 0.5) best = i;
            else break;
        }
        if (best < 0 && c.colStart[col] < c.colStart[col + 1]) best = c.colStart[col]; // inside a block: lowest
        return best < 0 ? -1 : c.slot << IDX_BITS | best;
    }

    // ---------------------------------------------------------------- node accessors

    public int x(int h) {
        NavChunk c = chunkOf(h);
        return (c.cx << 4) | (c.col[h & IDX_MASK] & 15);
    }

    public int z(int h) {
        NavChunk c = chunkOf(h);
        return (c.cz << 4) | (c.col[h & IDX_MASK] >> 4);
    }

    public int y(int h) {
        return chunkOf(h).y[h & IDX_MASK];
    }

    public int link(int h, int d) {
        return chunkOf(h).linkNode[(h & IDX_MASK) * 8 + d];
    }

    public int linkDy(int h, int d) {
        short s = chunkOf(h).linkDy[(h & IDX_MASK) * 8 + d];
        return s == NavChunk.NO_LINK ? Integer.MIN_VALUE : s;
    }

    public float pile(int h) {
        return chunkOf(h).pile[h & IDX_MASK];
    }

    public int count(int h) {
        return chunkOf(h).count[h & IDX_MASK];
    }

    /** Total nodes across built chunks. */
    public int nodeCount() {
        int n = 0;
        for (NavChunk c : slots) if (c != null) n += c.nodes();
        return n;
    }

    /** Random-ish stand in a block rectangle (for spawning into a city cell); -1 when none after a few tries. */
    public int anyStand(int x0, int z0, int size, java.util.function.IntPredicate ok, java.util.Random r) {
        for (int t = 0; t < 24; t++) {
            int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size);
            NavChunk c = chunk(x >> 4, z >> 4);
            if (c == null) continue;
            int col = (z & 15) << 4 | (x & 15);
            int a = c.colStart[col], b = c.colStart[col + 1];
            if (a == b) continue;
            int h = c.slot << IDX_BITS | (a + r.nextInt(b - a));
            if (ok == null || ok.test(h)) return h;
        }
        return -1;
    }
}
