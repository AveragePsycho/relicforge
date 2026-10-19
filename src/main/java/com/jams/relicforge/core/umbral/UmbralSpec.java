package com.jams.relicforge.core.umbral;

import com.jams.relicforge.core.rite.Rite;

/**
 * An Umbral rite's numbers, read back from its parameters (core.rite.UmbralRite composes them). Rare sinks and moves
 * through the dark; Fabled adds the shadow's hold (items and creatures) and its servants; Mythic swallows the light.
 *
 * @param dark           the brightest light (0-15) you can sink into; nightfall and eclipse patches are always dark
 * @param reach          how far through connected darkness you can come up behind a creature
 * @param seconds        how long you can stay sunk
 * @param items          stacks the hold keeps (0: no hold)
 * @param creatures      creatures the hold keeps (0: none)
 * @param servantSeconds how long a creature raised from the hold serves before it sinks back
 * @param swallowBelow   share of its health under which a creature can be swallowed (a shadow-bound one always can)
 * @param swallowMax     the largest creature (max health) the shadow can take
 * @param eclipseRadius  Mythic: how wide an eclipse swallows the light (0: no eclipse)
 * @param eclipseSeconds how long it lasts
 * @param eclipseRest    seconds before the next
 * @param chance         a hit rite's chance to step through the target's shadow (relics that don't cast it)
 */
public record UmbralSpec(int dark, double reach, double seconds, int items, int creatures, double servantSeconds,
                         double swallowBelow, double swallowMax, double eclipseRadius, double eclipseSeconds, double eclipseRest,
                         double chance) {

    /** Light levels run 0 to 15. */
    public static final int MAX_LIGHT = 15;
    /** How far a creature can be from you and still be swallowed by your shadow. */
    public static final double SWALLOW_RANGE = 6;
    /** Kills a servant makes per bond level; each level raises it 10% stronger. */
    public static final int KILLS_PER_BOND = 3, MAX_BOND = 5;
    public static final double BOND_STEP = 0.1;
    /** Seconds a servant that fell rests in the hold before it can rise again. */
    public static final int FALLEN_REST = 60;
    /** The first blow struck within this many ticks of coming up out of the dark lands harder (an ambush). */
    public static final int AMBUSH_TICKS = 40;
    public static final double AMBUSH = 1.5;

    public static UmbralSpec of(Rite rite) {
        return new UmbralSpec(Math.max(0, Math.min(MAX_LIGHT, rite.integer("dark", 7))), rite.num("reach", 16), rite.num("seconds", 8),
                Math.max(0, rite.integer("items", 0)), Math.max(0, rite.integer("creatures", 0)), rite.num("servant_seconds", 30),
                rite.num("swallow_below", 0.3), rite.num("swallow_max", 60), rite.num("eclipse_radius", 0), rite.num("eclipse_seconds", 0),
                rite.num("eclipse_rest", 90), rite.num("chance", 0.15));
    }

    public boolean hold() {
        return items > 0 || creatures > 0;
    }

    public boolean eclipse() {
        return eclipseRadius > 0 && eclipseSeconds > 0;
    }

    /** Whether light {@code light} is dark enough to sink into. */
    public boolean darkEnough(int light) {
        return light <= dark;
    }

    /**
     * Whether a creature at {@code health} of {@code maxHealth} can be swallowed: small enough for the shadow, and either
     * worn down below {@link #swallowBelow} or pinned by a shadow bind.
     */
    public boolean swallowable(double health, double maxHealth, boolean bound) {
        if (creatures <= 0 || maxHealth <= 0 || maxHealth > swallowMax) return false;
        return bound || health / maxHealth <= swallowBelow;
    }

    /** A servant's bond level from the kills it has made for you. */
    public static int bond(int kills) {
        return Math.max(0, Math.min(MAX_BOND, kills / KILLS_PER_BOND));
    }

    /** How much stronger a servant of that bond rises. */
    public static double bondBoost(int kills) {
        return 1 + BOND_STEP * bond(kills);
    }

    /**
     * Whether the path from one spot to another stays in the dark: {@code lights} are the light levels sampled along it,
     * one per block, with {@code patched} marking samples inside a nightfall or eclipse. One bright block in eight is let
     * through (a lamp you dart past), never two in a row.
     */
    public boolean connected(int[] lights, boolean[] patched) {
        int bright = 0, run = 0;
        for (int i = 0; i < lights.length; i++) {
            boolean ok = darkEnough(lights[i]) || (patched != null && i < patched.length && patched[i]);
            if (ok) {
                run = 0;
                continue;
            }
            bright++;
            if (++run > 1) return false;
        }
        return bright <= Math.max(0, lights.length / 8);
    }
}
