package com.jams.relicforge.core.covenant;

import com.jams.relicforge.core.rite.Rite;

/**
 * A covenant rite's numbers ({@code core.rite.CovenantRite}, rf447).
 *
 * @param capacity    spirits the covenant can hold
 * @param called      spirits out at once
 * @param power       share of what it was in life a spirit fights with, before its bond and traits
 * @param fusion      two spirits can be fused on the panel (Fabled up)
 * @param mantle      a called spirit can be worn as a mantle (Mythic)
 * @param worthy      bosses can be challenged to a Trial of Worth (Mythic)
 * @param inheritance share of a fallen spirit's bond the rest split (the inheritance motif raises it to all of it, and
 *                    the strongest takes one of its traits)
 * @param heirship    the inheritance motif: the strongest survivor takes one of the fallen's traits
 */
public record CovenantSpec(int capacity, int called, double power, boolean fusion, boolean mantle, boolean worthy, double inheritance,
                           boolean heirship) {

    /** A spirit is never more than this share of what it was. */
    public static final double MAX_POWER = 0.95;
    /** Bounds on a spirit's numbers, whatever it was. */
    public static final double MIN_HEALTH = 8, MAX_HEALTH = 200, MIN_ATTACK = 2, MAX_ATTACK = 24;
    /** Each relic level past the first adds this to a spirit's health and attack. */
    public static final double PER_LEVEL = 0.03;
    /** How long a called spirit stays out before it drifts back into the relic, in seconds. */
    public static final int SECONDS_OUT = 1800;
    /** A Mythic mantle lasts this long, and rests this long after, in seconds. */
    public static final int MANTLE_SECONDS = 30, MANTLE_REST = 60;

    public CovenantSpec {
        capacity = Math.max(1, capacity);
        called = Math.max(1, called);
        power = Math.max(0.1, Math.min(MAX_POWER, power));
        inheritance = Math.max(0, Math.min(1, inheritance));
    }

    public static CovenantSpec of(Rite r) {
        return new CovenantSpec(r.integer("capacity", 3), r.integer("called", 1), r.num("power", 0.6), r.flag("fusion"), r.flag("mantle"),
                r.flag("worthy"), r.num("inheritance", 0.5), r.flag("heirship"));
    }

    /** Traits one spirit can carry: two from a trial, one more with fusion, one more again at Mythic. */
    public int maxTraits() {
        return SpiritTraits.FROM_TRIAL + (fusion ? 1 : 0) + (mantle ? 1 : 0);
    }

    /** A spirit's max health, from a relic of {@code level} and {@code potency}. */
    public double health(Spirit s, int level, double potency) {
        return clamp(s.remains().health() * power * s.bondScale() * SpiritTraits.healthMultiplier(s.traits()) * scale(level, potency),
                MIN_HEALTH, MAX_HEALTH);
    }

    public double attack(Spirit s, int level, double potency) {
        return clamp(Math.max(2, s.remains().attack()) * power * s.bondScale() * SpiritTraits.attackMultiplier(s.traits()) * scale(level, potency),
                MIN_ATTACK, MAX_ATTACK);
    }

    private static double scale(int level, double potency) {
        return (1 + PER_LEVEL * Math.max(0, level - 1)) * potency;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
