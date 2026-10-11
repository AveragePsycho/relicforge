package com.jams.relicforge.core.cast;

import com.jams.relicforge.core.relic.RelicGenome;

/**
 * The fixed numbers behind each delivery, in one place so the runtime and the plain-language
 * explanation (core.explain.PowerExplainer) can never disagree.
 */
public final class DeliveryRules {
    private DeliveryRules() {}

    // Touch: charged strikes.
    public static final int TOUCH_BASE_STRIKES = 3;
    public static final int TOUCH_DURATION_TICKS = 160;
    /** Each strike delivers this share of a full hit. */
    public static final double STRIKE_INTENSITY = 0.6;

    // Blink: the arrival burst is this share of the area radius (3 blocks normally).
    public static final double BLINK_BURST_SHARE = 0.75;

    // Conjured terrain (spikes, walls) melts after this many ticks unless permanent.
    public static final int TERRAIN_TICKS = 200;
    /**
     * Terrain spikes (rf70) go for enemies first: each one in reach (the spike area plus this much) gets a
     * rebar spike through it, taking this share of a hit and held in place (rooted) until it melts.
     */
    public static final double SKEWER_REACH = 1.5, SKEWER_SHARE = 0.5;
    public static final int SKEWER_TICKS = 40;

    // Traps and sentinels.
    public static final int TRAP_TICKS = 600;
    public static final int MAX_TRAPS = 3;
    public static final int SENTINEL_TICKS = 240;
    public static final int SENTINEL_INTERVAL = 30;
    public static final int MAX_SENTINELS = 2;
    /** raise_dead (rf58): the dead claw up where you aim, hitting everything this close to the spot. */
    public static final double RAISE_RADIUS = 3;
    /** Sentinel sight: 16 blocks at the default 24-block range, scaled with extended_range. */
    public static double sentinelReach(CastProfile profile) {
        return 16 * profile.range() / 24.0;
    }

    /** Walls are 3 high from Rare up, 2 below. */
    public static int wallHeight(RelicGenome g) {
        return g.rarity().ordinal() >= 2 ? 3 : 2;
    }

    // Chains jump to creatures within this many blocks of the last one.
    public static final double CHAIN_HOP = 6;
    /** rf252: ticks a meteor (a delivery with the "meteor" look) is seen falling before it lands (cast.Targeting). */
    public static final int METEOR_TICKS = 16;

    // Secondary activation (sneak + cast).
    public static final int SECONDARY_COOLDOWN_TICKS = 100;
    public static final double SECONDARY_RADIUS = 24;
    public static final double ALLY_HEAL_RADIUS = 8;

    /** extended_duration stretches every lasting effect by half. */
    public static double durationScale(RelicGenome g) {
        return g.activeModifiers().contains("extended_duration") ? 1.5 : 1.0;
    }

    /** Pulses: channels every 5 ticks, toggles every second, orbiting blades twice a second. */
    public static int pulseTicks(CastMode mode, String delivery) {
        if (mode == CastMode.CHANNEL) return 5;
        return delivery.equals("orbiting_constructs") ? 10 : 20;
    }
}
