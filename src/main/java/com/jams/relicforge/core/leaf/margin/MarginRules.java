package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.stats.Stats;

import java.util.Map;
import java.util.Set;

/**
 * The Rubrics' and Seals' numbers (New Leaf depth pass, step 4), pure: what they do to a relic's cast profile and to
 * the Margin's stats. The server side that hooks them into hits, kills and casts is {@code leaf.margin.MarginKeys}.
 */
public final class MarginRules {
    private MarginRules() {}

    // Might.
    /** Plain Strokes: the share of armour melee blows ignore. */
    public static final double PLAIN_PEN = 0.40;
    /** Borrowed Hours: a hit under this share of max health is spread over {@link #BORROW_TICKS}. */
    public static final double BORROW_UNDER = 1 / 3.0;
    public static final int BORROW_TICKS = 80;
    /** Turn Aside: armour per whole 1% of move speed. */
    public static final double TURN_ARMOUR = 1;
    /** Spellblade Pommel: hand casts cost this much more; the pommel's cast waits this long between. */
    public static final double SPELLBLADE_COST = 1.5;
    public static final int SPELLBLADE_EVERY = 10;
    /** Bare Knuckle: extra crit damage unarmed, and what anything held hits for. */
    public static final double KNUCKLE_CRIT = 2.0, KNUCKLE_HELD = 0.5;
    /** Wild Swing: a hit rolls between these. */
    public static final double WILD_LOW = 0.5, WILD_HIGH = 1.8;
    /** Hollow Core: toughness. */
    public static final double HOLLOW_TOUGHNESS = 0.40;

    /** A relic's profile as the lit Rubrics and Seals bend it. Null stays null. */
    public static CastProfile cast(CastProfile p, Set<String> keys) {
        if (p == null || keys.isEmpty()) return p;
        double cost = 1, cooldown = 1;
        if (keys.contains("spellblade_pommel")) cost *= SPELLBLADE_COST;
        if (cost == 1 && cooldown == 1) return p;
        return new CastProfile(p.mode(), p.resource(), p.cost() * cost, p.costPerSecond() * cost, (int) Math.round(p.cooldownTicks() * cooldown),
                p.damage(), p.range(), p.radius(), p.extraTargets(), p.enemiesOnly(), p.lifestealFraction(), p.angle(), p.hop());
    }

    /**
     * The Margin's stats as the lit Rubrics and Seals change them ({@code margin} is changed in place). {@code moveElse}
     * is the move speed the reader has from everything but the Margin's own Turn Aside swap.
     */
    public static void stats(Map<String, Double> margin, Set<String> keys, double moveElse) {
        if (keys.contains("hollow_core")) margin.merge(Stats.TOUGHNESS, HOLLOW_TOUGHNESS, Double::sum);
        if (keys.contains("turn_aside") && moveElse > 0) {
            // Every 1% of move speed is a point of armour instead.
            margin.merge(Stats.ARMOR, Math.floor(moveElse * 100) * TURN_ARMOUR, Double::sum);
            margin.merge(Stats.MOVE_SPEED, -moveElse, Double::sum);
        }
    }

    /** Plain Strokes: what a melee blow is worth against {@code armour} when 40% of it is ignored. */
    public static double plainStrokes(double armour) {
        return 1 + Math.min(0.8, 0.04 * armour) * PLAIN_PEN;
    }

    /** Wild Swing: a roll in [0, 1) made a damage factor. */
    public static double wild(double roll) {
        return WILD_LOW + (WILD_HIGH - WILD_LOW) * roll;
    }

    /** Borrowed Hours: whether a hit of {@code amount} is spread out. */
    public static boolean borrows(double amount, double maxHealth) {
        return amount > 0 && amount < maxHealth * BORROW_UNDER;
    }
}
