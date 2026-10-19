package com.jams.relicforge.core.swarm;

/**
 * How a swarm's state and moments travel to the client (VfxPacket SWARM and SWARM_FX), shared by swarm.SwarmService
 * and client.vfx.SwarmFx so both read the same numbers.
 */
public final class SwarmLook {
    private SwarmLook() {}

    /** A cloud's mode, sent as {@code squad + 16 * mode}. */
    public static final int HOME = 0, OUT = 1, RETURN = 2, BROOD = 3, NEST = 4, SHIELD = 5, SPEAR = 6, WINGS = 7, SCATTER = 8;
    /** Squad indices 0-3 are the colony's; broods and nests use 4 and up (one cloud each, keyed by the entity they hang on). */
    public static final int BROOD_SQUAD = 4;

    /** Moments (SWARM_FX strength): a sting at a; a bite of food at a (b.x the block id); a nest hatching; ... */
    public static final int FX_STING = 0, FX_GRAZE = 1, FX_HATCH = 2, FX_SCATTER = 3, FX_GATHER = 4, FX_BASH = 5, FX_FLAP = 6,
            FX_LANCE = 7, FX_BLOCK = 8, FX_QUEEN = 9;

    /** A server sends a cloud's state this often (ticks); the client lets it go after {@link #EXPIRE} without one. */
    public static final int PULSE = 4, EXPIRE = 30;

    public static int code(int squad, int mode) {
        return squad + 16 * mode;
    }

    public static int squad(int code) {
        return Math.floorMod(code, 16);
    }

    public static int mode(int code) {
        return Math.floorDiv(code, 16);
    }

    /** Motes the client draws for {@code motes} living ones: all of a small swarm, fewer per mote as it grows. */
    public static int drawn(int motes) {
        if (motes <= 0) return 0;
        return (int) Math.min(90, Math.round(motes <= 24 ? motes * 1.5 : 36 + Math.sqrt(motes - 24) * 7));
    }
}
