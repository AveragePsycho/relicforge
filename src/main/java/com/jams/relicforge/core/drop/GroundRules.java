package com.jams.relicforge.core.drop;

/**
 * What happens to a keepsake (a relic, an artifact, a workpiece) lying loose in the world. It never
 * despawns and nothing burns or blows it up; what's left is the void, and there it is caught before
 * vanilla deletes it (64 blocks under the floor) and put back where it last lay safely, or at the
 * level's spawn if it never did, or if putting it back keeps failing (the ledge it lay on is gone).
 */
public final class GroundRules {
    private GroundRules() {}

    /** How far under the floor a falling keepsake is caught. Items fall at most about 4 blocks a tick. */
    public static final int CATCH_DEPTH = 8;
    /** After this many trips back to the same spot, the next goes to the spawn instead. */
    public static final int MAX_RETURNS = 3;

    /** Whether an item at this height has fallen out of the world and must be caught now. */
    public static boolean fellOut(double y, int minBuildHeight) {
        return y < minBuildHeight - CATCH_DEPTH;
    }

    /**
     * Whether the spot an item rests on is worth remembering as where to put it back: on the
     * ground, inside the world, and not in lava (where a player can't reach it).
     */
    public static boolean safeSpot(boolean onGround, boolean inLava, double y, int minBuildHeight) {
        return onGround && !inLava && y >= minBuildHeight;
    }

    public enum Target { LAST_SAFE, SPAWN }

    /**
     * Where a caught item goes: the last safe spot it lay on, unless it has none or has already been
     * put back there {@link #MAX_RETURNS} times without staying.
     */
    public static Target rescueTo(boolean hasSafeSpot, int returnsSoFar) {
        return hasSafeSpot && returnsSoFar < MAX_RETURNS ? Target.LAST_SAFE : Target.SPAWN;
    }
}
