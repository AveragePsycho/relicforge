package com.jams.relicforge.core.fortune;

import java.util.List;
import java.util.Locale;

/**
 * A charm a Fortune relic keeps in its case (the Fortune rite, rf450): each bends one kind of chance in
 * the bearer's favour, spending luck when it does. Copies of a charm raise its grade: tin, then silver
 * at {@link #SILVER} copies, gold at {@link #GOLD}.
 *
 * <p>A Rare relic only ever finds the three {@link #starter} charms (it comes with one of each); from
 * Fabled the rest turn up too.
 */
public enum Charm {
    /** A blow that didn't crit crits: a relic hit's or a melee blow's stat crit. */
    RABBIT_FOOT(Bend.CRIT, new double[] {0.20, 0.30, 0.40}, new int[] {4, 4, 3}),
    /** A blow aimed at you misses. */
    HORSESHOE(Bend.MISS, new double[] {0.10, 0.15, 0.20}, new int[] {6, 5, 5}),
    /** A creature you kill drops its loot twice. */
    FOUR_LEAF_CLOVER(Bend.DROPS, new double[] {0.25, 0.40, 0.55}, new int[] {5, 5, 4}),
    /** A chance roll of your relic that failed comes up after all: hit rites, chance rules, a double-or-nothing toss. */
    LUCKY_COIN(Bend.PROC, new double[] {0.20, 0.30, 0.40}, new int[] {3, 3, 2}),
    /** A creature you kill that dropped no relic or shard rolls for one again, at three times the odds. */
    CATS_EYE(Bend.TREASURE, new double[] {0.15, 0.25, 0.35}, new int[] {10, 9, 8}),
    /** A blow that would kill you leaves you standing on a little health; it rests a while after. */
    WISHBONE(Bend.FATE, new double[] {1, 1, 1}, new int[] {30, 25, 20});

    /** The kinds of chance a charm can bend. */
    public enum Bend {
        CRIT, MISS, DROPS, PROC, TREASURE, FATE
    }

    /** Copies for silver and gold. */
    public static final int SILVER = 3, GOLD = 6;
    /** Grade names, for lang keys: tin, silver, gold. */
    public static final List<String> GRADES = List.of("tin", "silver", "gold");
    /** Seconds a wishbone rests after it saves you, by grade. */
    static final int[] WISHBONE_REST = {180, 120, 90};
    /** What a wishbone leaves you with, as a share of max health. */
    public static final double WISHBONE_HEALTH = 0.2;

    private final Bend bend;
    private final double[] chance;
    private final int[] cost;

    Charm(Bend bend, double[] chance, int[] cost) {
        this.bend = bend;
        this.chance = chance;
        this.cost = cost;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Bend bend() {
        return bend;
    }

    /** Its chance to bend at {@code grade} (0 tin, 1 silver, 2 gold), before a relic's edge. */
    public double chance(int grade) {
        return chance[clamp(grade)];
    }

    /** Luck it spends at {@code grade}, before a relic's cost multiplier. */
    public int cost(int grade) {
        return cost[clamp(grade)];
    }

    /** A wishbone's rest after it saves you. */
    public static int wishboneRest(int grade) {
        return WISHBONE_REST[clamp(grade)];
    }

    /** The grade {@code copies} copies make: 0 tin, 1 silver, 2 gold (-1 for none). */
    public static int grade(int copies) {
        if (copies <= 0) return -1;
        return copies >= GOLD ? 2 : copies >= SILVER ? 1 : 0;
    }

    /** The three every Fortune relic starts with, and all a Rare relic ever finds. */
    public static List<Charm> starter() {
        return List.of(RABBIT_FOOT, HORSESHOE, FOUR_LEAF_CLOVER);
    }

    public static Charm byId(String id) {
        for (Charm c : values()) if (c.id().equals(id)) return c;
        return null;
    }

    private static int clamp(int grade) {
        return Math.max(0, Math.min(2, grade));
    }
}
