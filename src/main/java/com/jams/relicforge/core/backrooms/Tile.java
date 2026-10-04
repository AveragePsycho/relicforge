package com.jams.relicforge.core.backrooms;

/**
 * What the Backrooms layout puts in a block: a kind in the low byte and a variant above it
 * (a wallpaper pattern, a facing, a door's axis and whether it's a real exit). The Minecraft side
 * maps each code to a block state; nothing here knows about blocks.
 */
public final class Tile {
    private Tile() {}

    public static final int AIR = 0, CARPET = 1, CEILING = 2, FILLER = 3, LEDGE = 4,
            /** Wallpaper; variant = pattern. */
            WALL = 5,
            /** Wallpaper with a baseboard at the bottom; variant = pattern. */
            BASEBOARD = 6,
            /** Wallpaper with the baseboard on top, for rooms hung upside down; variant = pattern. */
            CROWN = 7,
            /** A stair you climb walking toward its facing (variant); STAIR_TOP hangs upside down. */
            STAIR = 8, STAIR_TOP = 9,
            /** A fluorescent panel facing the variant's direction: lit, flickering or dead. */
            LIGHT = 10, LIGHT_FLICKER = 11, LIGHT_DEAD = 12,
            /** An office door set in a wall, two blocks tall. Variant: bit 0 axis (1 = faces east/west), bit 1 a real exit. */
            DOOR_LOWER = 13, DOOR_UPPER = 14;

    /** Directions for variants. North is -z, east +x. */
    public static final int N = 0, E = 1, S = 2, W = 3, UP = 4, DOWN = 5;

    public static int of(int kind, int variant) {
        return kind | (variant << 8);
    }

    public static int kind(int code) {
        return code & 0xFF;
    }

    public static int variant(int code) {
        return code >>> 8;
    }

    public static int door(boolean upper, boolean facesX, boolean exit) {
        return of(upper ? DOOR_UPPER : DOOR_LOWER, (facesX ? 1 : 0) | (exit ? 2 : 0));
    }

    /** Whether you can stand in it. */
    public static boolean open(int code) {
        return kind(code) == AIR;
    }
}
