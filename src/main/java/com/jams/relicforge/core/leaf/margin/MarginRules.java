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

    // Finesse.
    /** Featherweight: the share of melee blows that glance off. */
    public static final double FEATHER_GLANCE = 0.25;
    /** Spent Spark: element power after a crit, and how long it lasts. */
    public static final double SPARK_POWER = 0.40;
    public static final int SPARK_TICKS = 160;
    /** Close Work: the near and far reach of its slope. */
    public static final double CLOSE_NEAR = 4, CLOSE_FAR = 24, CLOSE_SWING = 0.30;
    /** Untouched: how long unhit counts, and the two sides of it. */
    public static final int UNTOUCHED_AFTER = 80;
    public static final double UNTOUCHED_LESS = 0.8, UNTOUCHED_MORE = 1.2;
    /** Splinter and Twin Shot. */
    public static final int SPLINTER_SHOTS = 3, TWIN_EXTRA = 2;
    public static final double SPLINTER_SHARE = 0.4, TWIN_SHARE = 0.6;
    /** Shock Bloom: how far a burst reaches, how many it jumps to, and what it deals (of the dead foe's max health, capped). */
    public static final double BLOOM_REACH = 5, BLOOM_SHARE = 0.3, BLOOM_CAP = 12, BLOOM_WEAKER = 0.8;
    public static final int BLOOM_TARGETS = 3;

    /** Close Work: a relic hit's factor at {@code distance} blocks from its caster. */
    public static double close(double distance) {
        double t = Math.max(0, Math.min(1, (distance - CLOSE_NEAR) / (CLOSE_FAR - CLOSE_NEAR)));
        return 1 + CLOSE_SWING - 2 * CLOSE_SWING * t;
    }

    /** Untouched: damage taken, {@code sinceHit} ticks after the last hit. */
    public static double untouched(long sinceHit) {
        return sinceHit > UNTOUCHED_AFTER ? UNTOUCHED_LESS : UNTOUCHED_MORE;
    }

    /** Splinter and Twin Shot: a volley's shots and each one's share. */
    public static int shots(int shots, Set<String> keys) {
        if (keys.contains("splinter")) shots *= SPLINTER_SHOTS;
        if (keys.contains("twin_shot")) shots += TWIN_EXTRA;
        return shots;
    }

    public static double share(double share, Set<String> keys) {
        if (keys.contains("splinter")) share *= SPLINTER_SHARE;
        if (keys.contains("twin_shot")) share *= TWIN_SHARE;
        return share;
    }

    /** Wit to Speed: the attributes as the stats are fed from them (changed in place). */
    public static void attributes(Map<com.jams.relicforge.core.stats.Attribute, Double> a, Set<String> keys) {
        if (keys.contains("wit_to_speed")) {
            a.merge(com.jams.relicforge.core.stats.Attribute.FINESSE, a.getOrDefault(com.jams.relicforge.core.stats.Attribute.INTELLECT, 0.0), Double::sum);
            a.put(com.jams.relicforge.core.stats.Attribute.MIGHT, 0.0);
        }
    }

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
