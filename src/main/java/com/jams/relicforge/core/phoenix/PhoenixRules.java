package com.jams.relicforge.core.phoenix;

/**
 * The Phoenix's fixed rules (cornerstone 36; Jams 2026-10-24: it needs a downside and a very, very long cooldown).
 *
 * <p>Ashen, after a rebirth: max health halved, no healing from others' relics, hunger drains three times as fast, water
 * and rain hurt. Dying while Ashen is final: no rebirth, and nobody can revive you. Resting at a nest (a lit campfire on
 * a hay bale, sneaking beside it) ends it early for an ember.
 */
public final class PhoenixRules {
    private PhoenixRules() {}

    /** Ten minutes. */
    public static final int ASHEN_TICKS = 20 * 60 * 10;
    /** Ashen's max health, as a share of what it was. */
    public static final double ASHEN_HEALTH = 0.5;
    /** Hunger drains this many times as fast while Ashen. */
    public static final double ASHEN_HUNGER = 3;
    /** What water and rain take each second while Ashen. */
    public static final float WATER_HURT = 1.5f;
    /** Each record of a cause in the ash takes this much off that cause's damage, down to {@link #RESIST_FLOOR}. */
    public static final double RESIST_PER_ASH = 0.2, RESIST_FLOOR = 0.4;
    /** Each ember stack makes its bearer's fire this much hotter. */
    public static final double EMBER_HEAT = 0.12;
    /** Seconds of sneaking beside a nest that end Ashen early. */
    public static final int NEST_SECONDS = 5;
    /** How close to the nest's campfire counts as beside it. */
    public static final double NEST_REACH = 2.5;
    /** The slow_ash modifier: Ashen lasts this share as long, and the relic sleeps a day longer. */
    public static final double SLOW_ASH_SHARE = 0.5;
    /** The last_flame motif: below this share of health a cast burns hotter, and below the second, hotter still. */
    public static final double LAST_FLAME_LOW = 0.4, LAST_FLAME_LOWER = 0.2;
    public static final double LAST_FLAME_HOT = 1.25, LAST_FLAME_HOTTER = 1.5;
    /** The cinder payload: seconds it smoulders and the share of a hit it burns for each second. */
    public static final double CINDER_SECONDS = 5, CINDER_SHARE = 0.08;

    /** What a cast of a relic with last_flame deals, multiplied, at {@code healthShare} of its caster's health. */
    public static double lastFlame(double healthShare) {
        if (healthShare < LAST_FLAME_LOWER) return LAST_FLAME_HOTTER;
        if (healthShare < LAST_FLAME_LOW) return LAST_FLAME_HOT;
        return 1;
    }

    /** "3", "2.5": in-game days with a half when there is one. */
    public static String days(int ticks) {
        double d = Math.round(ticks / (double) PhoenixSpec.DAY * 2) / 2.0;
        return d == Math.rint(d) ? String.valueOf((int) d) : String.valueOf(d);
    }

    /** "1h 12m", "35m", "40s": time left on a clock of ticks. */
    public static String clock(int ticks) {
        int s = Math.max(0, ticks / 20);
        int h = s / 3600, m = (s % 3600) / 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return s + "s";
    }
}
