package com.jams.relicforge.core.cast;

/**
 * rf472: how long a relic waits between casts. Pure rules, read every time a profile is built (CastProfile.base) and
 * every time a sustained cast ends (CastingService.endSustained), so a retune reaches relics already in worlds: no
 * cooldown is stored on the item, only the genome it is worked out from.
 *
 * <p>Raised from the first numbers (an instant cast waited 20 * (1 + cost * 0.08) ticks, a channel 1 s and a toggle
 * 2 s whatever it was) because casts came back too fast, held ones most of all: a beam could be dropped and picked up
 * again a second later, so holding it cost nothing but the drain. Now a sustained cast also locks out for a share of
 * how long it was held.
 */
public final class CooldownRules {
    private CooldownRules() {}

    /** An instant cast: {@code 20 * (INSTANT_BASE + cost * INSTANT_PER_COST)} ticks (Common 2.3 s .. Mythic 7.5 s). */
    public static final double INSTANT_BASE = 1.5, INSTANT_PER_COST = 0.15;
    /** A channel's lockout before what it was held for (Common 2 s .. Mythic 5.5 s). */
    public static final double CHANNEL_BASE = 1.5, CHANNEL_PER_COST = 0.1;
    /** A toggle's lockout before what it was on for (Common 2.5 s .. Mythic 6 s). */
    public static final double TOGGLE_BASE = 2.0, TOGGLE_PER_COST = 0.1;
    /** A cooldown a delivery's own settings name (seconds in its data) is stretched by this much too. */
    public static final double SETTINGS_SCALE = 1.35;

    /** A channel waits this share of the time it was held on top of its lockout, up to {@link #CHANNEL_HELD_CAP}. */
    public static final double CHANNEL_HELD_SHARE = 0.5;
    public static final int CHANNEL_HELD_CAP = 300; // 15 s
    /** A toggle waits this share of the time it was on, up to {@link #TOGGLE_HELD_CAP}: forms and auras stay on long. */
    public static final double TOGGLE_HELD_SHARE = 0.25;
    public static final int TOGGLE_HELD_CAP = 200; // 10 s

    /** The lockout in ticks for a relic of this mode whose base cost (before tweaks) is {@code baseCost}. */
    public static int base(CastMode mode, double baseCost) {
        double s = switch (mode) {
            case INSTANT -> INSTANT_BASE + baseCost * INSTANT_PER_COST;
            case CHANNEL -> CHANNEL_BASE + baseCost * CHANNEL_PER_COST;
            case TOGGLE -> TOGGLE_BASE + baseCost * TOGGLE_PER_COST;
        };
        return (int) Math.round(20 * s);
    }

    /** A cooldown a delivery's settings give in seconds, in ticks. */
    public static int fromSettings(double seconds) {
        return (int) Math.round(20 * seconds * SETTINGS_SCALE);
    }

    /** The extra ticks a sustained cast of {@code mode} waits for having been held {@code heldTicks}. */
    public static int held(CastMode mode, int heldTicks) {
        if (heldTicks <= 0) return 0;
        return switch (mode) {
            case INSTANT -> 0;
            case CHANNEL -> Math.min(CHANNEL_HELD_CAP, (int) Math.round(heldTicks * CHANNEL_HELD_SHARE));
            case TOGGLE -> Math.min(TOGGLE_HELD_CAP, (int) Math.round(heldTicks * TOGGLE_HELD_SHARE));
        };
    }

    /** What a sustained cast waits once it ends after {@code heldTicks}: its profile's cooldown plus the held share. */
    public static int afterSustained(CastProfile profile, int heldTicks) {
        return profile.cooldownTicks() + held(profile.mode(), heldTicks);
    }
}
