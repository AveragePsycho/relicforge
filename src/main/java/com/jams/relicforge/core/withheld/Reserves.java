package com.jams.relicforge.core.withheld;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ground the Withheld Index's Vaults have claimed (Vault dungeons design, step 1: Vaults take precedence). Each built
 * Vault's box is listed here by dimension, and the world's other builders that redraw ground after it was built (the
 * Backrooms shuffle, the Research Floor's build and shift) write nothing inside one. What gets through anyway is put
 * back from the Vault's record (withheld.VaultRecords). Pure; read from any thread.
 */
public final class Reserves {
    private Reserves() {}

    /** A claimed box, inclusive on every side. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public Box {
            if (minX > maxX || minY > maxY || minZ > maxZ) throw new IllegalArgumentException("empty box");
        }

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        /** Whether the box's column (any height) holds x, z. */
        public boolean column(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        /** Whether it reaches into chunk cx, cz. */
        public boolean inChunk(int cx, int cz) {
            return (minX >> 4) <= cx && cx <= (maxX >> 4) && (minZ >> 4) <= cz && cz <= (maxZ >> 4);
        }

        /** Whether it overlaps the box x0..x1, z0..z1 (any height). */
        public boolean overlaps(int x0, int z0, int x1, int z1) {
            return minX <= x1 && x0 <= maxX && minZ <= z1 && z0 <= maxZ;
        }

        public int volume() {
            return (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    /** Boxes by dimension id, each under its owner's key (a suite's name). */
    private static final Map<String, Map<String, Box>> BY_DIM = new ConcurrentHashMap<>();
    private static final Map<String, List<Box>> FLAT = new ConcurrentHashMap<>();

    public static void put(String dim, String key, Box box) {
        for (Map<String, Box> m : BY_DIM.values()) m.remove(key);
        BY_DIM.computeIfAbsent(dim, d -> new ConcurrentHashMap<>()).put(key, box);
        flatten();
    }

    public static void remove(String key) {
        for (Map<String, Box> m : BY_DIM.values()) m.remove(key);
        flatten();
    }

    public static void clear() {
        BY_DIM.clear();
        FLAT.clear();
    }

    private static synchronized void flatten() {
        FLAT.clear();
        for (Map.Entry<String, Map<String, Box>> e : BY_DIM.entrySet())
            if (!e.getValue().isEmpty()) FLAT.put(e.getKey(), new CopyOnWriteArrayList<>(e.getValue().values()));
    }

    /** The boxes claimed in {@code dim}. */
    public static List<Box> in(String dim) {
        return FLAT.getOrDefault(dim, List.of());
    }

    public static boolean covers(String dim, int x, int y, int z) {
        for (Box b : in(dim)) if (b.contains(x, y, z)) return true;
        return false;
    }

    public static boolean anyInChunk(String dim, int cx, int cz) {
        for (Box b : in(dim)) if (b.inChunk(cx, cz)) return true;
        return false;
    }

    public static boolean overlaps(String dim, int x0, int z0, int x1, int z1) {
        for (Box b : in(dim)) if (b.overlaps(x0, z0, x1, z1)) return true;
        return false;
    }

    /** The most a Vault's record may hold, in blocks (a box past this isn't recorded). */
    public static final int MOST = 200_000;
}
