package com.jams.relicforge.core.martial;

import com.jams.relicforge.core.element.ElementBook;

/**
 * The fixed numbers behind the martial arts, in one place so the runtime and the explanation never disagree.
 * A whole cast's weapon multiplier and relic share live on {@link MartialArt}; here is how they split and what else
 * each art does. Ticks are game ticks (20 a second).
 */
public final class MartialRules {
    private MartialRules() {}

    /** A favoured weapon class adds this to both halves of every hit. */
    public static final double AFFINITY_BONUS = 0.25;
    /** Strikes reach this far past the caster's own reach (a bare-handed player reaches 3 blocks). */
    public static final double REACH_PAD = 0.5;
    /** A mob's reach when it has no reach of its own to read. */
    public static final double MOB_REACH = 3.0;
    /** What a bare hand hits for, in vanilla hearts, when the caster has no attack damage to read (a mob that can't attack). */
    public static final double FIST_DAMAGE = 2.0;
    /** Creatures in the air take this much more from an art (a launch sets them up). */
    public static final double AIRBORNE_BONUS = 0.3;
    /** How far in front a single-target strike looks: the dot product of aim and direction to the target. */
    public static final double FRONT_DOT = 0.6, NARROW_DOT = 0.82;

    // --- heavy blow: hold to wind up, let go to strike -----------------------------------------
    /** A full charge (2x the relic's charge factor) stuns for this long and breaks a raised shield. */
    public static final int HEAVY_STUN_TICKS = 20;
    public static final double HEAVY_FULL = 1.95;
    /** Weapon multiplier at a charge factor (1 for a tap, 2 for a full wind-up): 1.6x up to 3.2x. */
    public static double heavyWeapon(double factor) {
        return MartialArt.HEAVY_BLOW.weapon * Math.max(1, Math.min(2, factor));
    }
    /** A favoured heavy weapon cracks the ground: everything this close to the struck spot takes this share as well. */
    public static final double CRACK_RADIUS = 2.5, CRACK_SHARE = 0.3;

    // --- flurry ---------------------------------------------------------------------------------
    public static final int FLURRY_HITS = 5, FLURRY_HITS_FAVOURED = 7, FLURRY_GAP = 3;
    public static int flurryHits(boolean favoured) {
        return favoured ? FLURRY_HITS_FAVOURED : FLURRY_HITS;
    }

    // --- crescent wave --------------------------------------------------------------------------
    /** The wave flies this many blocks a tick, this far (scaled with the relic's range), this wide. */
    public static final double WAVE_SPEED = 1.3, WAVE_RANGE = 16, WAVE_HALF_WIDTH = 1.6, WAVE_HALF_HEIGHT = 0.9;
    public static double waveRange(double profileRange, boolean favoured) {
        return WAVE_RANGE * profileRange / 24.0 * (favoured ? 1.25 : 1.0);
    }
    public static double waveHalfWidth(double profileRadius, boolean favoured) {
        return WAVE_HALF_WIDTH * profileRadius / 4.0 * (favoured ? 1.4 : 1.0);
    }

    // --- shove ----------------------------------------------------------------------------------
    /** The kick sends a creature this fast (blocks a tick) and follows it this long for a slam. */
    public static final double SHOVE_SPEED = 1.6, SHOVE_LIFT = 0.35;
    public static final int SHOVE_FOLLOW = 12;
    /** A creature slammed into a wall or another creature takes this share of a relic hit (both of them). */
    public static final double SLAM_SHARE = 0.6;
    public static final int SLAM_STUN_TICKS = 15;

    // --- whirlwind ------------------------------------------------------------------------------
    /** Spinning slows you to a walk; a favoured weapon spins wider and drags enemies in. */
    public static final double WHIRL_RADIUS_BONUS = 1.0, WHIRL_PULL = 0.18;

    // --- launcher -------------------------------------------------------------------------------
    /** Upward speed of a launch (about 5 blocks; 7 favoured) and the window to follow it up with sneak-cast. */
    public static final double LAUNCH_UP = 1.05, LAUNCH_UP_FAVOURED = 1.3;
    public static final int FOLLOW_WINDOW = 30, FOLLOW_REACH_TICKS = 14;
    /** The air strike: its share of a cast, both halves, and how hard it spikes the target down. */
    public static final double AIR_SHARE = 0.6, SPIKE_DOWN = 1.4;
    public static final String FOLLOW_ACTION = "launch_follow";
    public static final int FOLLOW_PRIORITY = 4;

    // --- rend -----------------------------------------------------------------------------------
    /** Your next hits each mark what they hit, for this long; a detonation ruptures each mark for these shares. */
    public static final int REND_CHARGES = 6, REND_CHARGES_FAVOURED = 8, REND_TICKS = 200;
    public static final double REND_MARK_WEAPON = 0.3, REND_MARK_RELIC = 0.35;
    public static final int REND_MAX_MARKS = 8;
    public static final String REND_ACTION = "rend_burst";
    public static final int REND_PRIORITY = 4;

    // --- execute --------------------------------------------------------------------------------
    /** +2% per 1% of health the target is missing: an untouched target takes 1x, one at a tenth 2.8x. */
    public static double executeScale(double missingFraction) {
        return 1 + 2 * Math.max(0, Math.min(1, missingFraction));
    }

    // --- riposte --------------------------------------------------------------------------------
    public static final int GUARD_TICKS = 12, GUARD_TICKS_FAVOURED = 16, RIPOSTE_STUN_TICKS = 12;
    /** A projectile caught in the guard goes back this much faster. */
    public static final double REFLECT_SPEED = 1.3;

    // --- weapon throw ---------------------------------------------------------------------------
    public static final double THROW_SPEED = 1.5, RECALL_SPEED = 1.8, THROW_RANGE = 18;
    /** The way back hits for this share of the way out; an uncalled weapon flies home on its own after this long. */
    public static final double RECALL_SHARE = 0.7;
    public static final int THROW_HOLD_TICKS = 160;
    public static final String RECALL_ACTION = "weapon_recall";
    public static final int RECALL_PRIORITY = 5;

    // --- impale ---------------------------------------------------------------------------------
    public static final double IMPALE_LUNGE = 6, IMPALE_LUNGE_FAVOURED = 8;
    /** The charge runs this fast (blocks a tick); a skewered creature is driven on at this speed for this long, then flung. */
    public static final double IMPALE_SPEED = 1.2, IMPALE_CARRY_SPEED = 0.85, IMPALE_RELEASE = 0.9;
    public static final int IMPALE_CARRY_TICKS = 8;

    // --- leap slam ------------------------------------------------------------------------------
    public static final double LEAP_RANGE = 10, LEAP_RADIUS_FAVOURED = 1.5;
    public static final int LEAP_MAX_TICKS = 50;

    // --- grab -----------------------------------------------------------------------------------
    /** Held this long at most; thrown this fast. Too big a creature can't be lifted. */
    public static final int GRAB_MAX_TICKS = 60;
    public static final double GRAB_THROW_SPEED = 1.8, GRAB_MAX_WIDTH = 1.6, GRAB_MAX_HEIGHT = 3.0;
    /** While held, each pulse delivers the relic at this share of its normal channel pulse. */
    public static final double GRAB_HOLD_SHARE = 0.5;

    // --- warcry ---------------------------------------------------------------------------------
    public static final double WARCRY_RADIUS = 8;
    public static final int WARCRY_TAUNT_TICKS = 120, WARCRY_EDGE_TICKS = 160;
    /** Elements that frighten instead of taunting. */
    public static boolean frightens(String element) {
        return switch (ElementBook.base(element)) {
            case "psychic", "void", "necrotic", "blood" -> true;
            default -> false;
        };
    }

    // --- blade dance ----------------------------------------------------------------------------
    public static final int DANCE_TARGETS = 4, DANCE_GAP = 4;
    public static final double DANCE_REACH = 10;

    // --- severance ------------------------------------------------------------------------------
    /** The cut runs this far (scaled with range), this wide; the seam shows this long, its tell this long before. */
    public static final double SEVER_LENGTH = 30, SEVER_HALF_WIDTH = 1.2;
    public static final int SEVER_TELL = 6, SEVER_SEAM_TICKS = 80;
    public static double severLength(double profileRange) {
        return SEVER_LENGTH * profileRange / 24.0;
    }

    // --- thousand cuts --------------------------------------------------------------------------
    /** Everything this close stands still while the cuts fall, then shatters. */
    public static final double CUTS_RADIUS = 8;
    public static final int CUTS_TICKS = 30, CUTS_PULSES = 6;
    /** The share of the cast the small cuts deal together; the shatter deals the rest. */
    public static final double CUTS_SPLIT = 0.4;

    // --- shared ---------------------------------------------------------------------------------

    /** Damage multiplier for a weapon class on an art: 1, or 1 + the affinity bonus. */
    public static double affinity(MartialArt art, WeaponClass w) {
        return art.favours(w) ? 1 + AFFINITY_BONUS : 1;
    }

    /** The cooldown an art actually waits: the relic's own, or the art's floor if that is longer. */
    public static int cooldown(MartialArt art, int profileCooldown) {
        return Math.max(profileCooldown, art.cooldown);
    }
}
