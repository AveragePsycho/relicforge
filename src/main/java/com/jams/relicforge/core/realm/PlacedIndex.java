package com.jams.relicforge.core.realm;

import java.util.HashMap;
import java.util.Map;

/**
 * Which blocks of a dimension players put there (rf67), grouped by chunk. A fold's regrowth reads it: the world
 * grows back what was there naturally, never what someone built, so a fold can't duplicate a build. Positions are
 * packed as Minecraft packs a BlockPos ({@link #pack}).
 * <p>
 * Since polish package 4 the marks live in each chunk's own save, so only the chunks loaded now are held here, as
 * primitive sets. A chunk that has marks but isn't loaded is only known to have some ({@link #away}): asking about
 * it answers "built" to be safe, since everything that asks is about to take or overwrite blocks there.
 */
public final class PlacedIndex {
    private final Map<Long, Marks> byChunk = new HashMap<>();
    /** Chunks with marks that aren't held right now (their chunk is unloaded): treated as built throughout. */
    private final Marks away = new Marks();

    /** The same packing as BlockPos#asLong: 26 bits of x, 26 of z, 12 of y. */
    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int unpackX(long p) {
        return (int) (p >> 38);
    }

    public static int unpackY(long p) {
        return (int) (p << 52 >> 52);
    }

    public static int unpackZ(long p) {
        return (int) (p << 26 >> 38);
    }

    public static long chunkOf(int x, int z) {
        return chunkKey(x >> 4, z >> 4);
    }

    /** A chunk's key from its chunk coordinates. */
    public static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    /** @return whether that changed anything */
    public boolean add(int x, int y, int z) {
        return byChunk.computeIfAbsent(chunkOf(x, z), k -> new Marks()).add(pack(x, y, z));
    }

    /** @return whether that changed anything */
    public boolean remove(int x, int y, int z) {
        long chunk = chunkOf(x, z);
        Marks s = byChunk.get(chunk);
        if (s == null || !s.remove(pack(x, y, z))) return false;
        if (s.size == 0) byChunk.remove(chunk);
        return true;
    }

    public boolean contains(int x, int y, int z) {
        long chunk = chunkOf(x, z);
        Marks s = byChunk.get(chunk);
        return s != null && s.contains(pack(x, y, z)) || away.contains(chunk);
    }

    /** Whether any placed block stands in the columns x0..x1, z0..z1 (inclusive), at any height. */
    public boolean anyIn(int x0, int z0, int x1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                long key = chunkKey(cx, cz);
                if (away.contains(key)) return true;
                Marks s = byChunk.get(key);
                if (s == null) continue;
                for (long p : s.table) {
                    if (p == Marks.FREE) continue;
                    int x = unpackX(p), z = unpackZ(p);
                    if (x >= x0 && x <= x1 && z >= z0 && z <= z1) return true;
                }
            }
        }
        return false;
    }

    /** How many marks a held chunk has now (0 if it has none or isn't held). */
    public int count(long key) {
        Marks s = byChunk.get(key);
        return s == null ? 0 : s.size;
    }

    /**
     * How many of a chunk's blocks must be players' at once for it to count as settled (a home, a farm, a base),
     * not a torch on a cave wall or a block pillared up and left. Was 8 until the tone-down (T8A): 4.
     */
    public static final int SETTLED_AT = 4;

    /** Whether a held chunk has enough marks to be settled ({@link #SETTLED_AT}). */
    public boolean settles(long key) {
        return count(key) >= SETTLED_AT;
    }

    /** Marks held right now (chunks that are away aren't counted). */
    public int size() {
        int n = 0;
        for (Marks m : byChunk.values()) n += m.size;
        return n;
    }

    // --- chunks coming and going ---------------------------------------------------------------------

    /** A chunk's marks, as saved with it; null if it has none. */
    public long[] chunk(long key) {
        Marks s = byChunk.get(key);
        return s == null ? null : s.toArray();
    }

    /** A chunk's saved marks, read as it loads (added to any already held). */
    public void loadChunk(long key, long[] packed) {
        away.remove(key);
        if (packed.length == 0) return;
        Marks s = byChunk.computeIfAbsent(key, k -> new Marks());
        for (long p : packed) s.add(p);
    }

    /** A chunk has loaded (after its marks, if any, were read): it's no longer only known from afar. */
    public void arrived(long key) {
        away.remove(key);
    }

    /** Its chunk has been saved and unloaded: let go of its marks, remembering only that it has some. */
    public void unloadChunk(long key) {
        if (byChunk.remove(key) != null) away.add(key);
    }

    /** Remembers chunks with marks (from the dimension's own file) until they load. */
    public void away(long[] keys) {
        for (long k : keys) if (!byChunk.containsKey(k)) away.add(k);
    }

    /** Every chunk with marks, held or away: what the dimension's own file keeps. */
    public long[] built() {
        Marks all = new Marks();
        for (long k : byChunk.keySet()) all.add(k);
        for (long k : away.table) if (k != Marks.FREE) all.add(k);
        return all.toArray();
    }

    /** How many chunks have marks, held or away (changes when the dimension's file should be rewritten). */
    public int builtChunks() {
        int n = away.size;
        for (long k : byChunk.keySet()) if (!away.contains(k)) n++;
        return n;
    }

    /** Lets go of marks in a held chunk that fail the test (whatever stood there is gone); returns how many went. */
    public int prune(long key, java.util.function.LongPredicate keep) {
        Marks s = byChunk.get(key);
        if (s == null) return 0;
        int gone = 0;
        for (long p : s.toArray()) {
            if (!keep.test(p) && s.remove(p)) gone++;
        }
        if (s.size == 0) byChunk.remove(key);
        return gone;
    }

    /** Chunk key to its packed positions (held chunks only). */
    public Map<Long, long[]> export() {
        Map<Long, long[]> out = new HashMap<>();
        byChunk.forEach((k, v) -> out.put(k, v.toArray()));
        return out;
    }

    /** Adds packed positions saved by {@link #export} (the chunk key is worked out again from each). */
    public void load(long[] packed) {
        for (long p : packed) {
            byChunk.computeIfAbsent(chunkOf(unpackX(p), unpackZ(p)), k -> new Marks()).add(p);
        }
    }

    /** Takes one chunk's marks out of this index (for moving marks from the old one-file save). */
    public long[] take(long key) {
        Marks s = byChunk.remove(key);
        return s == null ? null : s.toArray();
    }

    public boolean isEmpty() {
        return byChunk.isEmpty() && away.size == 0;
    }

    /**
     * An open-addressed set of longs: a few bytes a mark instead of a boxed Long in a HashSet. {@link #FREE} is
     * x = -2^25, which no world position (nor chunk key in this index) reaches.
     */
    static final class Marks {
        static final long FREE = Long.MIN_VALUE;
        long[] table = filled(8);
        int size;

        private static long[] filled(int n) {
            long[] t = new long[n];
            java.util.Arrays.fill(t, FREE);
            return t;
        }

        private static int slot(long v, int mask) {
            long h = v * 0x9E3779B97F4A7C15L;
            return (int) (h ^ (h >>> 32)) & mask;
        }

        boolean contains(long v) {
            int mask = table.length - 1;
            for (int i = slot(v, mask); ; i = (i + 1) & mask) {
                if (table[i] == FREE) return false;
                if (table[i] == v) return true;
            }
        }

        boolean add(long v) {
            if ((size + 1) * 4 > table.length * 3) grow();
            int mask = table.length - 1;
            for (int i = slot(v, mask); ; i = (i + 1) & mask) {
                if (table[i] == v) return false;
                if (table[i] == FREE) {
                    table[i] = v;
                    size++;
                    return true;
                }
            }
        }

        boolean remove(long v) {
            int mask = table.length - 1;
            int i = slot(v, mask);
            while (table[i] != v) {
                if (table[i] == FREE) return false;
                i = (i + 1) & mask;
            }
            // Backward-shift deletion, so lookups never need tombstones.
            int gap = i;
            for (int j = (i + 1) & mask; table[j] != FREE; j = (j + 1) & mask) {
                int home = slot(table[j], mask);
                // Move j into the gap unless its home lies cyclically in (gap, j].
                if (gap <= j ? (home <= gap || home > j) : (home <= gap && home > j)) {
                    table[gap] = table[j];
                    gap = j;
                }
            }
            table[gap] = FREE;
            size--;
            return true;
        }

        long[] toArray() {
            long[] out = new long[size];
            int n = 0;
            for (long v : table) if (v != FREE) out[n++] = v;
            return out;
        }

        private void grow() {
            long[] old = table;
            table = filled(old.length * 2);
            size = 0;
            for (long v : old) if (v != FREE) add(v);
        }
    }
}
