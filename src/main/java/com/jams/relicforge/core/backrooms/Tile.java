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
            DOOR_LOWER = 13, DOOR_UPPER = 14,
            /** Still water, a block deep, over carpet (the flooded room). You wade through it. */
            WATER = 15,
            /** A cubicle partition, a block high; variant: which of N, E, S, W (bits 0-3) it joins. */
            PARTITION = 16,
            /**
             * Office furniture, variant = facing (N, E, S or W); a monitor's bit 2: still on. Bit 3 on furniture or
             * a partition ({@link #WET}): it stands in water.
             */
            DESK = 17, MONITOR = 18, CHAIR = 19;

    /** The variant bit for furniture and partitions standing in water (waterlogged). */
    public static final int WET = 8, PARTITION_WET = 16;

    /**
     * A desk's place in a long desk (variant bits 4-5): on its own, the end with the panel leg, between, the end
     * with the drawer pedestal. The leg is at the desk's left seen from its front (the model's low x), the
     * pedestal at its right.
     */
    public static final int DESK_SINGLE = 0, DESK_LEG = 1, DESK_MIDDLE = 2, DESK_PEDESTAL = 3, DESK_SECTION = 16;

    public static int deskSection(int variant) {
        return (variant >> 4) & 3;
    }

    /** Carpet variants: a damp patch, and its dark core. */
    public static final int DAMP = 1, MOLD = 2;
    /** Ceiling variants: a water-stained tile, a tile gone (a dark gap above), an air vent. */
    public static final int STAINED = 1, MISSING = 2, VENT = 3;
    /**
     * Wallpaper wear and fixtures (bits 2-4 of a WALL or BASEBOARD variant): an outlet above the baseboard,
     * an air vent under the ceiling, a water streak (its top block and where it fades), peeling paper.
     */
    public static final int PLAIN = 0, OUTLET = 1, WALL_VENT = 2, STREAK = 3, STREAK_END = 4, PEEL = 5;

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

    /**
     * Wallpaper (WALL or BASEBOARD) with {@code decor} on the two faces across the wall line: {@code alongZ}
     * for a wall running north-south (decor on its east and west faces), else on its north and south faces.
     */
    public static int wall(int kind, int pattern, int decor, boolean alongZ) {
        return of(kind, pattern | (decor << 2) | (alongZ ? 32 : 0));
    }

    /** A wallpaper tile's pattern, decor and axis. */
    public static int pattern(int code) {
        return variant(code) & 3;
    }

    public static int decor(int code) {
        return (variant(code) >> 2) & 7;
    }

    public static boolean alongZ(int code) {
        return (variant(code) & 32) != 0;
    }

    /** One half of an office door facing {@code facing} (N, E, S or W), backed by wallpaper {@code pattern}. */
    public static int door(boolean upper, int facing, boolean exit, int pattern, boolean flipped) {
        return of(upper ? DOOR_UPPER : DOOR_LOWER, facing | (exit ? 4 : 0) | (pattern << 3) | (flipped ? 32 : 0));
    }

    /** A fluorescent panel on a wall, facing {@code facing}, backed by wallpaper {@code pattern}. */
    public static int wallLight(int kind, int facing, int pattern) {
        return of(kind, facing | (pattern << 3));
    }

    /** Whether you can stand in it (air, or the shallow water of a flooded room). */
    public static boolean open(int code) {
        return kind(code) == AIR || kind(code) == WATER;
    }
}
