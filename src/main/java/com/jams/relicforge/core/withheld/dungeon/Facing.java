package com.jams.relicforge.core.withheld.dungeon;

/** Which way a socket opens (Vault dungeons step 3): the four sides and up and down. Turning is clockwise seen from above. */
public enum Facing {
    NORTH(0, 0, -1), EAST(1, 0, 0), SOUTH(0, 0, 1), WEST(-1, 0, 0), UP(0, 1, 0), DOWN(0, -1, 0);

    public final int dx, dy, dz;

    Facing(int dx, int dy, int dz) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public boolean vertical() {
        return dy != 0;
    }

    public Facing opposite() {
        return switch (this) {
            case NORTH -> SOUTH;
            case SOUTH -> NORTH;
            case EAST -> WEST;
            case WEST -> EAST;
            case UP -> DOWN;
            case DOWN -> UP;
        };
    }

    /** Turned {@code quarters} quarter turns clockwise (up and down stay). */
    public Facing turn(int quarters) {
        if (vertical()) return this;
        Facing[] ring = {NORTH, EAST, SOUTH, WEST};
        int i = switch (this) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            default -> 3;
        };
        return ring[Math.floorMod(i + quarters, 4)];
    }
}
