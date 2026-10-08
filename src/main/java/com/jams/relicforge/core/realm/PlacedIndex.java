package com.jams.relicforge.core.realm;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Which blocks of a dimension players put there (rf67), grouped by chunk so a chunk's worth can be
 * saved as one array. A fold's regrowth reads it: the world grows back what was there naturally,
 * never what someone built, so a fold can't duplicate a build. Positions are packed as Minecraft
 * packs a BlockPos ({@link #pack}).
 */
public final class PlacedIndex {
    private final Map<Long, Set<Long>> byChunk = new HashMap<>();

    /** The same packing as BlockPos#asLong: 26 bits of x, 26 of z, 12 of y. */
    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static long chunkOf(int x, int z) {
        return ((long) (x >> 4) << 32) | ((z >> 4) & 0xFFFFFFFFL);
    }

    /** @return whether that changed anything */
    public boolean add(int x, int y, int z) {
        return byChunk.computeIfAbsent(chunkOf(x, z), k -> new HashSet<>()).add(pack(x, y, z));
    }

    /** @return whether that changed anything */
    public boolean remove(int x, int y, int z) {
        long chunk = chunkOf(x, z);
        Set<Long> s = byChunk.get(chunk);
        if (s == null || !s.remove(pack(x, y, z))) return false;
        if (s.isEmpty()) byChunk.remove(chunk);
        return true;
    }

    public boolean contains(int x, int y, int z) {
        Set<Long> s = byChunk.get(chunkOf(x, z));
        return s != null && s.contains(pack(x, y, z));
    }

    /** Whether any placed block stands in the columns x0..x1, z0..z1 (inclusive), at any height. */
    public boolean anyIn(int x0, int z0, int x1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                Set<Long> s = byChunk.get(((long) cx << 32) | (cz & 0xFFFFFFFFL));
                if (s == null) continue;
                for (long p : s) {
                    int x = (int) (p >> 38), z = (int) (p << 26 >> 38);
                    if (x >= x0 && x <= x1 && z >= z0 && z <= z1) return true;
                }
            }
        }
        return false;
    }

    public int size() {
        return byChunk.values().stream().mapToInt(Set::size).sum();
    }

    /** Chunk key to its packed positions, for saving. */
    public Map<Long, long[]> export() {
        Map<Long, long[]> out = new HashMap<>();
        byChunk.forEach((k, v) -> out.put(k, v.stream().mapToLong(Long::longValue).toArray()));
        return out;
    }

    /** Adds packed positions saved by {@link #export} (the chunk key is worked out again from each). */
    public void load(long[] packed) {
        for (long p : packed) {
            int x = (int) (p >> 38), z = (int) (p << 26 >> 38);
            byChunk.computeIfAbsent(chunkOf(x, z), k -> new HashSet<>()).add(p);
        }
    }
}
