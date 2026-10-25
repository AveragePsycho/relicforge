package com.jams.relicforge.core.compose;

/**
 * P7b (audit 2026-10-25, finding 15): what Blindness, Darkness and Mining Fatigue do to a creature that isn't a player.
 * Vanilla mobs never read their own Blindness or Darkness, and Mining Fatigue only slows their arm's swing, so the payloads
 * that lean on them (the Backrooms' Spitball, Room 217 and Cold Plunge, the Department Heads' Lights-Out and Chlorine,
 * the Shadow element's hit) did nothing in PvE. effect.MobSenses applies these; bosses keep their senses.
 */
public final class MobSenseRules {
    private MobSenseRules() {}

    /** A blinded creature loses what it hunts beyond this many blocks; a darkened one beyond the second. */
    public static final double BLIND_REACH = 4, DARK_REACH = 8;
    /** How much of its follow range a blinded or darkened creature keeps. */
    public static final double BLIND_FOLLOW = 0.3, DARK_FOLLOW = 0.6;
    /** Mining Fatigue's tired arms: each level takes this share off a creature's blows, to at most {@link #FATIGUE_MAX}. */
    public static final double FATIGUE_PER_LEVEL = 0.2, FATIGUE_MAX = 0.6;
    /** Ticks between checks of each creature's senses. */
    public static final int CHECK_TICKS = 10;

    /** The share of its blow a creature with Mining Fatigue at {@code amplifier} (0 for level I) lands. */
    public static double fatigueBlow(int amplifier) {
        return 1 - Math.min(FATIGUE_MAX, FATIGUE_PER_LEVEL * (Math.max(0, amplifier) + 1));
    }

    /** The share of its follow range a creature keeps, blinded and/or darkened. */
    public static double follow(boolean blind, boolean dark) {
        return blind ? BLIND_FOLLOW : dark ? DARK_FOLLOW : 1;
    }

    /** How far a creature, blinded and/or darkened, can still keep track of what it hunts (no limit when neither). */
    public static double reach(boolean blind, boolean dark) {
        return blind ? BLIND_REACH : dark ? DARK_REACH : Double.MAX_VALUE;
    }
}
