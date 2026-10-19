package com.jams.relicforge.core.hemo;

import com.jams.relicforge.core.rite.Rite;

/**
 * A hemomancy rite's numbers ({@code core.rite.HemomancyRite}, rf443).
 *
 * @param forms    whether casting shapes blood forms (the bloodshaping delivery); otherwise the relic only pays in blood
 * @param capacity the reservoir's size, in health points (a heart is 2)
 * @param ratio    health one point of Mana costs
 * @param drink    share of a kill's max health that flows into the reservoir
 * @param power    the blood forms' strength (times their share of a relic hit)
 * @param grip     seconds a blood grip holds a creature still (0: none; Fabled forms)
 * @param moon     seconds a Blood Moon lasts (0: none; Mythic)
 * @param sovereign Mythic: every other relic in your core may pay the Mana it lacks in blood
 * @param clot     share of the health a cast takes that heals back ({@code clotting})
 */
public record HemoSpec(boolean forms, double capacity, double ratio, double drink, double power, double grip, double moon,
                       boolean sovereign, double clot) {

    /** How long spilled blood stays on the ground, in ticks. */
    public static final int POOL_TICKS = 60 * 20;
    /** How close a pool must be for a cast to draw from it, in blocks. */
    public static final double POOL_REACH = 2.5;
    /** Most blood one pool holds. */
    public static final double POOL_MAX = 12;
    /** Standing in a pool drinks this much a second into the reservoir. */
    public static final double DRINK_PER_SECOND = 1.0;
    /** A kill never pours in more than this. */
    public static final double DRINK_MAX = 8;
    /** Seconds clotting takes to heal what a cast took. */
    public static final int CLOT_SECONDS = 8;
    /** The Blood Moon wants the reservoir this full, takes all of it, then rests this long (s). */
    public static final double MOON_FILL = 0.75;
    public static final int MOON_REST = 180;
    /** Under the Blood Moon: how far it reaches, how much more everything bleeds, and how much harder blood forms hit. */
    public static final double MOON_RADIUS = 48, MOON_SPILL = 2, MOON_POWER = 1.25;
    /** A blood grip reaches this far, and holds bosses this long at most (s). */
    public static final double GRIP_REACH = 16, GRIP_BOSS = 0.5;
    /** Red blood: share of what a form deals given back as health. */
    public static final double RED_DRINK = 0.15;

    public HemoSpec {
        capacity = Math.max(2, capacity);
        ratio = Math.max(0.05, ratio);
        drink = Math.max(0, Math.min(1, drink));
        power = Math.max(0.1, power);
        grip = Math.max(0, grip);
        moon = Math.max(0, moon);
        clot = Math.max(0, Math.min(1, clot));
    }

    public static HemoSpec of(Rite r) {
        return new HemoSpec(r.flag("forms"), r.num("capacity", 10), r.num("ratio", 0.5), r.num("drink", 0.25), r.num("power", 1),
                r.num("grip", 0), r.num("moon", 0), r.flag("sovereign"), r.num("clot", 0));
    }

    /** Health a cast of {@code manaCost} Mana costs. */
    public double cost(double manaCost) {
        return Math.max(0.5, manaCost * ratio);
    }

    /** What a kill of a creature with {@code maxHealth} pours into the reservoir. */
    public double drinkOf(double maxHealth) {
        return Math.min(DRINK_MAX, Math.max(1, maxHealth * drink));
    }

    /** A pool's drawn radius for the blood it holds. */
    public static double poolRadius(double amount) {
        return Math.min(1.6, 0.35 + 0.18 * Math.sqrt(Math.max(0, amount)));
    }
}
