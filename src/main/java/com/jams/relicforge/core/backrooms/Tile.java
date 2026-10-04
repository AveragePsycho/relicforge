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
            /** A fluorescent panel: lit, flickering or dead. Variant: bits 0-2 its facing, 3-4 the wallpaper on its back (wall panels). */
            LIGHT = 10, LIGHT_FLICKER = 11, LIGHT_DEAD = 12,
            /**
             * An office door set in a wall, two blocks tall, seen from one side only (the back is wallpaper).
             * Variant: bits 0-1 the way it faces, bit 2 a real exit, bits 3-4 the wallpaper, bit 5 hung upside down.
             */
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

    /** One half of an office door facing {@code facing} (N, E, S or W), backed by wallpaper {@code pattern}. */
    public static int door(boolean upper, int facing, boolean exit, int pattern, boolean flipped) {
        return of(upper ? DOOR_UPPER : DOOR_LOWER, facing | (exit ? 4 : 0) | (pattern << 3) | (flipped ? 32 : 0));
    }

    /** A fluorescent panel on a wall, facing {@code facing}, backed by wallpaper {@code pattern}. */
    public static int wallLight(int kind, int facing, int pattern) {
        return of(kind, facing | (pattern << 3));
    }

    /** Whether you can stand in it. */
    public static boolean open(int code) {
        return kind(code) == AIR;
    }
}
