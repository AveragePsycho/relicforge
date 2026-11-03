package com.jams.relicforge.core.facsimile;

/**
 * What a mimic can see of the world around it, read only. Coordinates are blocks relative to the
 * block its feet are in (x east, y up, z south). The Minecraft side answers from the level, with
 * kinds from block tags; tests answer from a little voxel scene.
 */
public interface Surroundings {

    /** The block there as an id, such as {@code minecraft:stone}; air is {@code minecraft:air}. */
    String block(int x, int y, int z);

    /** The block there as its whole state ({@code id[prop=value,...]}); by default only its id. */
    default String state(int x, int y, int z) {
        return block(x, y, z);
    }

    /** Whether it's a full block you can't walk through. */
    boolean solid(int x, int y, int z);

    /** Whether there's nothing there a disguise would have to push aside (air, or grass and the like). */
    boolean empty(int x, int y, int z);

    /**
     * Whether the block there is of a kind: {@code stone} (rock ore grows in: stone, deepslate and
     * their kin, netherrack), {@code soil} (grass, dirt, moss), {@code log}, {@code leaves},
     * {@code door}, {@code stairs}, {@code station} (a workstation players set down: a crafting table, a furnace...).
     */
    boolean is(int x, int y, int z, String kind);

    /** Whether there's open sky straight above it. */
    boolean sky(int x, int y, int z);

    /** Whether it's open water (water with nothing in it you'd bump into): where the Abyss's mimics hide (Abyss step 3). */
    default boolean water(int x, int y, int z) {
        return false;
    }
}
