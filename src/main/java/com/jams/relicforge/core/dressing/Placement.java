package com.jams.relicforge.core.dressing;

/**
 * One growth block to place. {@code data}: for {@link Growth#FILM} the faces it covers (bit = Direction 3D data value:
 * 0 down, 1 up, 2 north, 3 south, 4 west, 5 east); for wall growth the wall it hangs on (2..5); for {@link Growth#NEST}
 * the axis it runs along (0 x, 1 z) with its second block at +1 on that axis; otherwise 0. {@code tier} 1..3 = stage
 * (film also 0: a patch's loose fringe).
 */
public record Placement(int x, int y, int z, Growth growth, int data, int tier) {
    public static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
    /** Offsets for the six faces, indexed as above. */
    public static final int[][] DIR = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
}
