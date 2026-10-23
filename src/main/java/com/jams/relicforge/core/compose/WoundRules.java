package com.jams.relicforge.core.compose;

/**
 * The numbers behind the damage payloads' wounds (2026-10-23, relic-powers/damage-payloads): what a primitive does when
 * its data leaves a number out, and the maths the runtime (effect.Wounds) and the explanations share.
 */
public final class WoundRules {
    private WoundRules() {}

    // rupture: a crystal grows in the target and pops
    public static final double RUPTURE_FUSE_SECONDS = 1.5;
    public static final double RUPTURE_SHARE = 0.9;
    public static final double RUPTURE_ADD = 0.2;
    public static final int RUPTURE_MAX_ADDS = 3;
    public static final double RUPTURE_RADIUS = 1.5;
    /** A beam or aura arms one crystal per target this often. */
    public static final int RUPTURE_REARM_TICKS = 40;

    // impact: shoved into something
    public static final double IMPACT_STRENGTH = 1.2;
    public static final double IMPACT_SHARE = 0.8;
    public static final double IMPACT_SPLASH = 0.4;
    public static final int IMPACT_WINDOW_TICKS = 20;

    // barbs: shards left in the body, torn out by the caster's next blow
    public static final double BARB_SHARE = 0.25;
    public static final int BARB_MAX = 3;
    public static final double BARB_SECONDS = 8;
    /** A beam or aura leaves one barb per target this often. */
    public static final int BARB_PULSE_TICKS = 20;

    // lacerate: a bleed that runs faster on the move
    public static final double LACERATE_STILL = 0.06;
    public static final double LACERATE_MOVING = 0.18;
    public static final double LACERATE_SECONDS = 6;
    /** Blocks it must cover in a second to count as moving. */
    public static final double MOVING_BLOCKS = 0.6;

    // shrapnel: shards out of the far side
    public static final double SHRAPNEL_SHARE = 0.4;
    public static final double SHRAPNEL_RANGE = 6;
    public static final double SHRAPNEL_ANGLE = 30;
    public static final int SHRAPNEL_COUNT = 5;

    // spillover: overkill leaps on
    public static final int SPILL_JUMPS = 3;
    public static final double SPILL_KEEP = 0.8;
    public static final double SPILL_RANGE = 6;

    // breach: through shields, wards, absorption and plating
    public static final double BREACH_MULTIPLIER = 2;
    public static final double BREACH_STRIP = 0.5;

    // grievous: no healing for a while (shorter on players, Jams 5A)
    public static final double GRIEVOUS_SECONDS = 6;
    public static final double GRIEVOUS_PLAYER_SECONDS = 3;

    // aftershock: the ground cracks out from the blow a moment later
    public static final double AFTERSHOCK_DELAY_SECONDS = 1;
    public static final double AFTERSHOCK_RADIUS = 3;
    public static final double AFTERSHOCK_SHARE = 0.6;
    public static final double AFTERSHOCK_HOBBLE_SECONDS = 1;

    /** A rupture's pop: its share, and {@code add} more for each time it was struck again (at most {@code maxAdds}). */
    public static double rupturePop(double share, double add, int adds, int maxAdds) {
        return share + add * Math.max(0, Math.min(adds, maxAdds));
    }

    /** What a jump of spillover carries on: the overkill it had, kept to {@code keep}. */
    public static double spill(double overkill, double keep) {
        return Math.max(0, overkill) * Math.max(0, Math.min(1, keep));
    }

    /** A bleed's share a second: faster for something on the move. */
    public static double bleed(double still, double moving, double blocksLastSecond) {
        return blocksLastSecond >= MOVING_BLOCKS ? moving : still;
    }

    /** Whether something {@code along} blocks along the shot's way and {@code across} off it is in a cone of {@code angleDegrees}. */
    public static boolean inCone(double along, double across, double range, double angleDegrees) {
        if (along <= 0 || along > range) return false;
        return Math.atan2(Math.abs(across), along) <= Math.toRadians(angleDegrees / 2);
    }
}
