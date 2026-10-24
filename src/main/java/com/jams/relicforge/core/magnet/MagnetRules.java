package com.jams.relicforge.core.magnet;

/**
 * How poles pull and push (cornerstone 27), pure: opposites pull together, likes push apart, harder the closer and the
 * more iron there is about them. A pole is +1 (north) or -1 (south); 0 is uncharged.
 */
public final class MagnetRules {
    private MagnetRules() {}

    public static final int NORTH = 1, SOUTH = -1, NONE = 0;

    /** Iron worn makes a creature far more magnetic: half again for each piece (chainmail counts), up to this many. */
    public static final double PER_IRON_PIECE = 0.5;
    /** A metal block (iron, a rail, an anvil...) charged is this many times a plain one; a lodestone more. */
    public static final double METAL = 3, LODESTONE = 4;
    /** Bosses barely move to a field. */
    public static final double BOSS = 0.2;

    /** A creature's pull from its iron: one plain, half again for each iron piece. */
    public static double ironFactor(int ironPieces) {
        return 1 + PER_IRON_PIECE * Math.max(0, Math.min(4, ironPieces));
    }

    /**
     * The change of speed (blocks a tick) a pole {@code a} of magnetism {@code ma} gets from pole {@code b} of strength
     * {@code mb} at distance {@code d}, positive toward b and negative away; nothing beyond {@code field}.
     */
    public static double push(int a, double ma, int b, double mb, double d, double field, double force) {
        if (a == NONE || b == NONE || d > field || d <= 0) return 0;
        double fall = 1 / Math.max(1, d * d * 0.25) * (1 - d / field * 0.5);
        double mag = Math.min(MagnetSpec.MAX_PUSH, force * ma * mb * fall * 0.1);
        return a == b ? -mag : mag;
    }

    /** The other pole. */
    public static int flip(int pole) {
        return -pole;
    }

    /** Off, north, south, off: what the bearer's own pole turns to on a press. */
    public static int next(int pole) {
        return pole == NONE ? NORTH : pole == NORTH ? SOUTH : NONE;
    }

    public static String name(int pole) {
        return pole == NORTH ? "north" : pole == SOUTH ? "south" : "none";
    }

    public static int of(String name) {
        return switch (name) {
            case "north" -> NORTH;
            case "south" -> SOUTH;
            default -> NONE;
        };
    }
}
