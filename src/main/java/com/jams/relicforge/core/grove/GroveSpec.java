package com.jams.relicforge.core.grove;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Grove rite's numbers as the game uses them (core.rite.GroveRite composes them; grove.GroveService and the plants
 * read them), plus the growth rules every plant follows. Pure, so the tests can walk a plant from seed to full growth.
 *
 * @param plants  most plants standing at once (the oldest withers for a new one)
 * @param grow    seconds an untended seed of plain haste takes to grow full
 * @param power   how hard its plants work (a multiplier on each species' share)
 * @param health  a plain-vigour plant's health
 * @param library seeds the relic's library holds
 * @param cross   whether it may cross seeds (Fabled up)
 * @param tree    whether it may raise a World Tree (Mythic)
 * @param chance  a hit rite's chance to plant
 */
public record GroveSpec(int plants, double grow, double power, double health, int library, boolean cross, boolean tree, double chance) {
    /** A plant starts working this far grown, at half strength; it's at full strength grown. */
    public static final double ACT_FROM = 0.35;
    /** Each of your own plants this close (up to {@link #MAX_NEIGHBOURS}) makes a grove tended; so do you, this close. */
    public static final double NEIGHBOUR_REACH = 8, KEEPER_REACH = 16;
    public static final int MAX_NEIGHBOURS = 3;
    public static final double PER_NEIGHBOUR = 0.2, KEEPER_BONUS = 0.4;
    /** A standing World Tree speeds every plant of its relic in its dimension by this much. */
    public static final double TREE_GROWTH = 1.5;
    /** The World Tree: its health, its reach (it wards and mends like an oak and a healing tree together). */
    public static final double TREE_HEALTH = 300, TREE_REACH = 10;
    /** How close to one of your plants (or the tree) you must stand to take the root road. */
    public static final double ROAD_REACH = 8;
    /**
     * rf512 (Jams 2026-10-23: players prebuilt arenas for boss fights): a Grove relic hits this much as hard as its
     * rank would give, unless it rolled the {@link #SLOW_GROWING} motif, which gives the damage back for growing its
     * plants {@link #SLOW_GROW} times as slowly and waiting {@link #SLOW_COOLDOWN} times as long between casts.
     */
    public static final double DAMAGE_CUT = 0.6, SLOW_GROW = 2.5, SLOW_COOLDOWN = 2.5;
    public static final String SLOW_GROWING = "slow_growing";
    /** XP levels a crossing costs (none in creative). */
    public static final int CROSS_LEVELS = 1;
    /** A plant sprouted by a seedling hit on a relic without the rite: a bramble that withers this soon (seconds). */
    public static final int STRAY_SECONDS = 30;

    public static GroveSpec of(Rite rite) {
        return new GroveSpec(Math.max(1, rite.integer("plants", 4)), Math.max(10, rite.num("grow", 150)), rite.num("power", 1),
                Math.max(4, rite.num("health", 24)), Math.max(2, rite.integer("library", 6)), rite.flag("cross"), rite.flag("tree"),
                rite.num("chance", 0.25));
    }

    /** How much faster than untended a plant grows: its grove, its keeper near, a World Tree standing. */
    public static double tended(int neighbours, boolean keeperNear, boolean treeStanding) {
        double t = 1 + PER_NEIGHBOUR * Math.min(MAX_NEIGHBOURS, Math.max(0, neighbours)) + (keeperNear ? KEEPER_BONUS : 0);
        return treeStanding ? t * TREE_GROWTH : t;
    }

    /** Growth a plant gains in {@code ticks} (0 to 1 is seed to full). */
    public double growth(Seed seed, double tended, long ticks) {
        return ticks <= 0 ? 0 : ticks * seed.haste() * tended / (grow * 20);
    }

    /** How hard a plant this far grown works: nothing as a seedling, half from {@link #ACT_FROM}, full when grown. */
    public static double strength(double growth) {
        if (growth < ACT_FROM) return 0;
        if (growth >= 1) return 1;
        return 0.5 + 0.5 * (growth - ACT_FROM) / (1 - ACT_FROM);
    }

    /** 0: a seedling, 1: young (working), 2: grown. */
    public static int stage(double growth) {
        return growth >= 1 ? 2 : growth >= ACT_FROM ? 1 : 0;
    }

    /** A plant's most health. */
    public double health(Seed seed) {
        return Math.round(health * seed.vigour());
    }
}
