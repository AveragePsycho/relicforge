package com.jams.relicforge.core.withheld;

/**
 * The Ballast suite's numbers (Withheld Index S5, behind the Bathysphere): a trim gauge from Light (negative) to Heavy
 * (positive), set a step at a time. Heavy sinks, stands its ground and stomps; Light falls gently, runs fast and is
 * thrown far. Pure.
 */
public final class BallastRules {
    private BallastRules() {}

    /** How far the gauge goes either way by tier (Rare, Fabled, Mythic). */
    public static int range(int tierFromRare) {
        return tierFromRare <= 0 ? 2 : 3;
    }

    /** One dive in the Abyss this many blocks down (heavy, under water) grows the trim gauge a step each way. */
    public static final double DEEP_DIVE = 160;

    /** The steps the Dive Log adds to the gauge. */
    public static int deepBonus(double abyssBest) {
        return abyssBest >= DEEP_DIVE ? 1 : 0;
    }

    /** The trim after a step of {@code by}, held in range. */
    public static int step(int trim, int by, int range) {
        return Math.max(-range, Math.min(range, trim + by));
    }

    /** How much knockback is kept at {@code trim}: none at full Heavy 3, twice as much at Light 2, 2.5 times at Light 3. */
    public static double knockback(int trim) {
        if (trim >= 0) return Math.max(0, 1 - trim / 3.0);
        return 1 - 0.5 * trim;
    }

    /** How fast a Heavy bearer sinks in water (blocks per tick, added each tick). */
    public static double sink(int trim) {
        return trim <= 0 ? 0 : 0.03 * trim;
    }

    /** A Heavy landing's stomp: damage for a fall of {@code blocks}, or 0 under 3 blocks. */
    public static double stomp(double blocks, int trim) {
        if (trim <= 0 || blocks < 3) return 0;
        return Math.min(30, (blocks - 2) * 0.8 * trim);
    }

    /** A Heavy stomp's reach. */
    public static double stompReach(int trim) {
        return 2 + trim;
    }

    /** overburden: the share for {@code above} solid blocks over it (a tenth per block, up to ten). */
    public static double overburden(double share, int above) {
        return share * Math.max(0, Math.min(10, above)) / 10.0;
    }

    /** the_bends: the share for {@code blocks} moved (a twentieth per block, at most twice the share a second). */
    public static double bends(double share, double blocks) {
        return Math.min(share * 2, share * blocks / 20.0);
    }

    /** Crush Depth (Mythic): its reach and how long it holds. */
    public static final double CRUSH_REACH = 8;
    public static final int CRUSH_TICKS = 8 * 20;
}
