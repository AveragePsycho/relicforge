package com.jams.relicforge.core.control;

/**
 * The numbers behind the telekinesis delivery (rf94c): hold the cast to grip what you aim at (a
 * creature, or a loose block torn out of the ground) and carry it in the air in front of you; let go
 * and it is thrown along your aim. Ticks throughout; distances in blocks.
 */
public final class TelekinesisRules {
    private TelekinesisRules() {}

    /** Held things float this far from your eyes: where they were caught, kept within these. */
    public static final double MIN_HOLD = 2.5, MAX_HOLD = 6;
    /** Each tick the held thing closes this share of the gap to where it should be, at most {@link #MAX_SPEED}. */
    public static final double SPRING = 0.35, MAX_SPEED = 1.1;
    /** Players are never held longer than this (control effects on players stay short). */
    public static final int PLAYER_MAX_TICKS = 40;
    /** With no pulse of the channel for this long, the grip is gone (a bearer stopped channelling). */
    public static final int LOST_TICKS = 12;
    /** A throw: this speed along the aim, more at higher rarity (rarity ordinal 0 to 4). */
    public static double throwSpeed(int rarity) {
        return 1.5 + 0.2 * Math.max(0, Math.min(4, rarity));
    }
    /** A thrown thing hurts what it slams into (or what it hits) for this share of the relic's damage, at full speed. */
    public static final double SLAM_SHARE = 0.8;
    /** Slower than this, a thrown thing has stopped being a missile. */
    public static final double SLAM_SPEED = 0.45;
    /** How long after the throw it still counts as thrown. */
    public static final int THROWN_TICKS = 40;
    /** Blocks this hard or harder can't be torn out (stone is 1.5, obsidian 50). */
    public static final float MAX_HARDNESS = 3f;

    /** Where the held thing should be: its catch distance, kept within the hold limits. */
    public static double holdDistance(double caught) {
        return Math.max(MIN_HOLD, Math.min(MAX_HOLD, caught));
    }

    /** One tick's steering speed toward the hold point, {@code gap} blocks away. */
    public static double steer(double gap) {
        return Math.min(MAX_SPEED, Math.max(0, gap) * SPRING);
    }

    /** Slam damage share for an impact at {@code speed}: none below {@link #SLAM_SPEED}, full at the throw speed. */
    public static double slam(double speed, double thrown) {
        if (speed < SLAM_SPEED || thrown <= SLAM_SPEED) return 0;
        return SLAM_SHARE * Math.min(1, (speed - SLAM_SPEED) / (thrown - SLAM_SPEED));
    }
}
