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

    /** Lowest and highest y the nav is built for (a band round the city's streets and towers). */
    int minY();

    int maxY();
}
