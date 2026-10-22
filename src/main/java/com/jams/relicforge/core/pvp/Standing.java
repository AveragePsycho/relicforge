package com.jams.relicforge.core.pvp;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Collection;

/**
 * Backrooms PvP (pvp/backrooms-pvp-design.md section 4, P3A): a player's effective level, for comparing two players and
 * nothing else. Level, plus half the relic points in the core (an emblem counts its best member), plus the worn artifact
 * pieces' and worn titles' points, the gear part capped at {@link #GEAR_CAP}. The one place the mod reads a build: bosses
 * and the Backrooms read the fight (core.fight.FightRead), never this. Pure.
 */
public record Standing(int level, double relics, double artifacts, double titles) {
    /** The most gear can add to a level. */
    public static final double GEAR_CAP = 40;
    /** Relic points count at this share. */
    public static final double RELIC_SHARE = 0.5;

    /** A slotted relic's points: Common 0.5 .. Mythic 7. */
    public static double relicPoints(Rarity r) {
        return switch (r) {
            case COMMON -> 0.5;
            case UNCOMMON -> 1;
            case RARE -> 2;
            case FABLED -> 4;
            case MYTHIC -> 7;
        };
    }

    /** A worn artifact piece's points: Common 0 .. Mythic 3. */
    public static double artifactPoints(Rarity r) {
        return switch (r) {
            case COMMON -> 0;
            case UNCOMMON -> 0.5;
            case RARE -> 1;
            case FABLED -> 2;
            case MYTHIC -> 3;
        };
    }

    /** A worn title's points: Common and Uncommon 0.5 .. Mythic 3. */
    public static double titlePoints(Rarity r) {
        return switch (r) {
            case COMMON, UNCOMMON -> 0.5;
            case RARE -> 1;
            case FABLED -> 2;
            case MYTHIC -> 3;
        };
    }

    /**
     * @param relics    the best relic in each core slot that holds one
     * @param artifacts each worn artifact piece (armour, weapon in hand, trinkets)
     * @param titles    each worn title
     */
    public static Standing of(int level, Collection<Rarity> relics, Collection<Rarity> artifacts, Collection<Rarity> titles) {
        double r = 0, a = 0, t = 0;
        for (Rarity x : relics) r += relicPoints(x);
        for (Rarity x : artifacts) a += artifactPoints(x);
        for (Rarity x : titles) t += titlePoints(x);
        return new Standing(Math.max(1, level), r * RELIC_SHARE, a, t);
    }

    /** What the gear adds to the level, capped. */
    public double gear() {
        return Math.min(GEAR_CAP, relics + artifacts + titles);
    }

    public double total() {
        return level + gear();
    }
}
