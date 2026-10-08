package com.jams.relicforge.core.realm;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

/**
 * Doorway anchors (rf141): which side of a door is its doorstep, and how many doors a fold relic may
 * anchor. Sides are horizontal directions as 2D data values: south 0, west 1, north 2, east 3.
 */
public final class Doorstep {
    private Doorstep() {}

    /** Doorways a relic may anchor by rarity when its rite predates rf141 (no "doorways" parameter). */
    public static int limit(Rite rite, Rarity rarity) {
        int n = rite.integer("doorways", -1);
        if (n >= 0) return n;
        return switch (rarity) {
            case FABLED -> 2;
            case MYTHIC -> 4;
            default -> 0;
        };
    }

    /**
     * The side of a door someone stands on: you pass through a door along its facing, so it's the facing
     * or its opposite, whichever {@code (dx, dz)} (from the door's centre to them) leans toward.
     */
    public static int side(int facing, double dx, double dz) {
        int[] v = step(facing);
        return v[0] * dx + v[1] * dz >= 0 ? Math.floorMod(facing, 4) : Math.floorMod(facing + 2, 4);
    }

    /** The block step (x, z) toward a side. */
    public static int[] step(int side) {
        return switch (Math.floorMod(side, 4)) {
            case 0 -> new int[] {0, 1};
            case 1 -> new int[] {-1, 0};
            case 2 -> new int[] {0, -1};
            default -> new int[] {1, 0};
        };
    }
}
