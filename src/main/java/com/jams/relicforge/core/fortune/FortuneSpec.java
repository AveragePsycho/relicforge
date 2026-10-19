package com.jams.relicforge.core.fortune;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Fortune rite's numbers (core.rite.FortuneRite), read from its parameters.
 *
 * @param maxLuck      the luck meter's size
 * @param regenSeconds seconds per point of luck it refills by itself while the relic is equipped
 * @param killLuck     luck each kill brings while it's equipped
 * @param relicKill    extra luck when the relic itself makes the kill (its kill trigger; 0 for a pure passive)
 * @param costMult     what bends cost, as a multiple of the charms' own costs
 * @param edge         added to every charm's chance (loaded dice)
 * @param slots        charms set at once
 * @param debtCap      the most luck it lets you borrow
 * @param streak       seconds a Lucky Streak lasts (cast through roll_the_bones; 0 for none)
 * @param findChance   a kill's chance to turn up a charm for the case
 * @param fabled       whether it finds every charm (Fabled and up), not only the starter three
 * @param rerolls      times it may reroll its relic's own shifts (a Mythic's 1)
 * @param coinOdds     a double-or-nothing toss's odds of heads (loaded dice weigh it)
 */
public record FortuneSpec(int maxLuck, double regenSeconds, int killLuck, int relicKill, double costMult, double edge,
                          int slots, int debtCap, int streak, double findChance, boolean fabled, int rerolls, double coinOdds) {

    public static FortuneSpec of(Rite rite) {
        return new FortuneSpec(rite.integer("max_luck", 50), Math.max(0.25, rite.num("regen", 3)), rite.integer("kill_luck", 2),
                rite.integer("relic_kill", 0), Math.max(0.1, rite.num("cost", 1)), rite.num("edge", 0), Math.max(1, rite.integer("slots", 2)),
                rite.integer("debt_cap", 25), rite.integer("streak", 0), rite.num("find", 0.04), rite.flag("fabled"),
                rite.integer("rerolls", 0), rite.num("coin", 0.5));
    }

    /** What {@code charm} spends at {@code grade} on this relic: at least 1. */
    public int cost(Charm charm, int grade) {
        return Math.max(1, (int) Math.round(charm.cost(grade) * costMult));
    }

    /** {@code charm}'s chance on this relic: its grade's plus the relic's edge, sure in a streak. */
    public double chance(Charm charm, int grade, boolean streaking) {
        if (streaking) return 1;
        return Math.min(1, charm.chance(grade) + (charm.bend() == Charm.Bend.FATE ? 0 : edge));
    }
}
