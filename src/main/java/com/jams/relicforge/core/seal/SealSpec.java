package com.jams.relicforge.core.seal;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Seals rite's numbers, read from its {@link Rite} (core.rite.SealsRite composes them).
 *
 * @param slots     talismans the case holds
 * @param strength  the seal's strength: nothing heavier than this fits (Sealed#weightOf), and a creature only once it's
 *                  worn down to {@link #HEALTH_PER} health a point of it
 * @param creatures creatures can be sealed (Fabled)
 * @param casts     casts (relic shots) and lightning can be sealed (Fabled)
 * @param bosses    part of a boss's power can be sealed for a fight (Mythic)
 * @param iron      the iron_seal modifier: a stronger seal and a slot more
 */
public record SealSpec(int slots, int strength, boolean creatures, boolean casts, boolean bosses, boolean iron) {
    /** Sealing reaches this far (a shot coming at you, a block, a creature); a seal-marked creature from {@link #MARK_REACH}. */
    public static final double REACH = 8, MARK_REACH = 32;
    /** A creature fits once its health is down to this much a point of strength (twice that if it's seal-marked). */
    public static final double HEALTH_PER = 4;
    /** A lightning bolt that struck this near, this recently (ticks), can still be sealed. */
    public static final double LIGHTNING_REACH = 12;
    public static final int LIGHTNING_TICKS = 40;
    /** A boss's sealed power: it deals this much less for {@link #BOSS_SECONDS}; one seal a boss each {@link #BOSS_REST_SECONDS}. */
    public static final double BOSS_WEAKEN = 0.3;
    public static final int BOSS_SECONDS = 60, BOSS_REST_SECONDS = 300;
    /** Let out, a boss's power does its attack this many times over, within these bounds. */
    public static final double BOSS_POWER_TIMES = 6, BOSS_POWER_MIN = 20, BOSS_POWER_MAX = 120;
    /** The trap_seal motif: a talisman lies this long, springs at this reach; a bearer keeps this many down. */
    public static final int TRAP_SECONDS = 60, TRAPS = 3;
    public static final double TRAP_REACH = 2;

    public static SealSpec of(Rite rite) {
        return new SealSpec(rite.integer("slots", 3), rite.integer("strength", 4), rite.flag("creatures"), rite.flag("casts"),
                rite.flag("bosses"), rite.flag("iron"));
    }

    /** Whether this rank can seal a thing of {@code kind} at all. */
    public boolean opens(String kind) {
        return switch (kind) {
            case Sealed.PROJECTILE, Sealed.BLOCK, Sealed.FLUID -> true;
            case Sealed.CREATURE -> creatures;
            case Sealed.CAST, Sealed.LIGHTNING -> casts;
            case Sealed.BOSS -> bosses;
            default -> false;
        };
    }

    /** Whether a thing of {@code weight} fits this seal. */
    public boolean holds(int weight) {
        return weight <= strength;
    }

    /** Whether a creature at {@code health} is worn down enough to seal. */
    public boolean subdued(double health, boolean marked) {
        return health <= strength * HEALTH_PER * (marked ? 2 : 1);
    }
}
