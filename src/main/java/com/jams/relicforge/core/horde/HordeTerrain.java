package com.jams.relicforge.core.horde;

/**
 * What the horde reads of the world: which blocks a body can't stand inside. The game backs it with chunk sections
 * (horde.HordeLevel), the offline sim and tests with a plain voxel array ({@link VoxelTerrain}).
 */
public interface HordeTerrain {
    /** A block a body collides with (and so can stand on). */
    boolean solid(int x, int y, int z);

    /** A block sight can't pass (by default anything solid). */
    default boolean opaque(int x, int y, int z) {
        return solid(x, y, z);
    }

    /**
     * Fills {@code bits} with which blocks of chunk (cx, cz) are {@link #solid} over rows [y0, y1]: bit
     * {@code (y-y0)<<8 | z<<4 | x} (local x, z). {@code bits} comes zeroed. False when the chunk can't be read now
     * (not loaded): the caller then asks {@link #solid} block by block. Implementations read a chunk's storage in one
     * pass; this default asks block by block.
     */
    default boolean fillSolid(int cx, int cz, int y0, int y1, long[] bits) {
        int bx = cx << 4, bz = cz << 4;
        for (int y = y0; y <= y1; y++)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++)
                    if (solid(bx + x, y, bz + z)) {
                        int b = (y - y0) << 8 | z << 4 | x;
                        bits[b >>> 6] |= 1L << b;
                    }
        return true;
    }

    /**
     * How high the top of the block at (x, y, z) is, in sixteenths (1..16): a bottom slab 8, carpet 1, soul sand 14,
     * a full block (and anything taller, a fence or wall) 16. Only asked of {@link #solid} blocks a body stands on.
     */
    default int topSixteenths(int x, int y, int z) {
        return 16;
    }

    /**
     * As {@link #fillSolid(int, int, int, int, long[])}, also setting in {@code partial} (same bit layout, zeroed) the
     * solid blocks whose top is lower than a full block ({@link #topSixteenths} under 16). By default none are.
     */
    default boolean fillSolid(int cx, int cz, int y0, int y1, long[] bits, long[] partial) {
        return fillSolid(cx, cz, y0, y1, bits);
    }

    /** Lowest and highest y the nav is built for (a band round the city's streets and towers). */
    int minY();

    int maxY();
}
