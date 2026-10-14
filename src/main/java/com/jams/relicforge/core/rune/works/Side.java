package com.jams.relicforge.core.rune.works;

import java.util.ArrayList;
import java.util.List;

/**
 * The six sides of a block, as the works core sees them (Runeworks). Named and ordered like Minecraft's
 * {@code Direction} (down, up, north, south, west, east), so the game side maps them by ordinal or name.
 */
public enum Side {
    DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);

    public final int dx, dy, dz;

    Side(int dx, int dy, int dz) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public Side opposite() {
        return values()[ordinal() ^ 1];
    }

    public boolean vertical() {
        return dy != 0;
    }

    /** The four sides square to this one (the directions along a face carved on this side). */
    public List<Side> across() {
        List<Side> out = new ArrayList<>(4);
        for (Side s : values()) if (s != this && s != opposite()) out.add(s);
        return out;
    }

    /** The four sides round the horizontal. */
    public static final List<Side> FLAT = List.of(NORTH, SOUTH, WEST, EAST);
}
