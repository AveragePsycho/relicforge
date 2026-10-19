package com.jams.relicforge.core.plague;

import java.util.List;

/**
 * The numbers behind Contagion (cornerstone idea 20, core.rite.ContagionRite): what each symptom does at each tier, how
 * each way to spread reaches the next host, what evolving costs, how many hosts a strain can hold, and who can never
 * catch it. Pure; plague.ContagionService reads these every pulse.
 *
 * <p>A strain is up to five symptoms and four ways to spread, each at tier 0 (it hasn't got it) to {@link #MAX_TIER}.
 * Every new host earns the strain points ({@link Strain#points}); from Fabled up the relic panel spends them on the
 * next tier of a symptom or a way to spread ({@link #cost}).
 */
public final class PlagueRules {
    private PlagueRules() {}

    public static final String ROT = "rot", FEVER = "fever", MADNESS = "madness", WASTING = "wasting", LETHARGY = "lethargy";
    public static final String AIR = "air", TOUCH = "touch", WATER = "water", BLOOD = "blood";
    /** Everything a strain can show, in the order the panel lists them. */
    public static final List<String> SYMPTOMS = List.of(ROT, FEVER, MADNESS, WASTING, LETHARGY);
    /** Every way a strain can travel, in the order the panel lists them. */
    public static final List<String> VECTORS = List.of(AIR, TOUCH, WATER, BLOOD);
    public static final int MAX_TIER = 3;

    /** Points to buy tier n of a symptom or way to spread (index n; tier 0 is free). */
    static final int[] COST = {0, 2, 5, 10};

    /** Ticks between symptom and spread pulses. */
    public static final int PULSE = 20;
    /** Seconds a recovered host can't catch the same strain again. */
    public static final int IMMUNE_SECONDS = 60;
    /** Seconds Blightward keeps a creature from catching any strain after it cures one. */
    public static final int WARD_IMMUNE_SECONDS = 120;
    /** Most new hosts one host passes the strain to in a pulse (more in a pandemic). */
    public static final int SPREADS_PER_PULSE = 2, PANDEMIC_SPREADS = 3;
    /** A pandemic holds three times the hosts, spreads half again as often and one and a half blocks farther. */
    public static final double PANDEMIC_HOSTS = 3, PANDEMIC_CHANCE = 1.5, PANDEMIC_REACH = 1.5;
    /** The dormant modifier: symptoms come on this much harder once they wake; it spreads at this share while asleep. */
    public static final double DORMANT_POWER = 1.5, DORMANT_SPREAD = 0.5;
    /** The outbreak motif: a host dying bursts over this radius, infecting all of it and hurting it for this share of a hit. */
    public static final double OUTBREAK_RADIUS = 4, OUTBREAK_SHARE = 0.5;
    /** Bosses suffer the symptoms at this share and never go mad. */
    public static final double BOSS_SHARE = 0.5;
    /** How far a flare-up (sneak-cast, Fabled up) reaches your hosts, and how much harder their symptoms bite that once. */
    public static final double FLARE_RADIUS = 24, FLARE_POWER = 2.0;
    /** Rests between flare-ups, seconds. */
    public static final int FLARE_REST = 12;
    /** How far the sowing cast reaches. */
    public static final double SOW_RANGE = 20;

    /** Hosts a strain can hold at once, by rarity tier (Rare up). */
    static final int[] HOSTS = {4, 6, 8, 16, 24};
    /** Seconds a host carries the strain before it recovers (or dies), by rarity tier. */
    static final int[] SECONDS = {15, 15, 20, 30, 40};

    public static int hosts(int tier, boolean alone) {
        int h = HOSTS[clampTier(tier)];
        return alone ? (int) Math.round(h * 1.5) : h;
    }

    public static int seconds(int tier, boolean alone) {
        return SECONDS[clampTier(tier)] + (alone ? 10 : 0);
    }

    /** The cap with the pandemic on or off. */
    public static int cap(int hosts, boolean pandemic) {
        return pandemic ? (int) Math.round(hosts * PANDEMIC_HOSTS) : hosts;
    }

    private static int clampTier(int t) {
        return Math.max(0, Math.min(HOSTS.length - 1, t));
    }

    /** Points the next tier of {@code id} costs from tier {@code have}, or -1 at the top. */
    public static int cost(int have) {
        return have >= MAX_TIER ? -1 : COST[Math.max(0, have) + 1];
    }

    /** Points spent to bring something from tier {@code from} to tier {@code to}. */
    public static int spent(int from, int to) {
        int s = 0;
        for (int t = Math.max(0, from) + 1; t <= Math.min(MAX_TIER, to); t++) s += COST[t];
        return s;
    }

    public static boolean symptom(String id) {
        return SYMPTOMS.contains(id);
    }

    public static boolean vector(String id) {
        return VECTORS.contains(id);
    }

    // --- symptoms ------------------------------------------------------------------------------------

    /** Rot: a share of a relic hit every second. */
    public static double rotShare(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.05, 0.08, 0.12}[Math.min(MAX_TIER, tier)];
    }

    /** Fever: heat, a share of a relic hit every second (on top of the weakness). */
    public static double feverShare(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.03, 0.05, 0.08}[Math.min(MAX_TIER, tier)];
    }

    /** Fever's weakness, a vanilla amplifier (-1: none). */
    public static int feverWeakness(int tier) {
        return tier <= 0 ? -1 : tier >= 3 ? 1 : 0;
    }

    /** Madness: the chance each second a host turns on the nearest creature. */
    public static double madness(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.12, 0.2, 0.3}[Math.min(MAX_TIER, tier)];
    }

    /** How far a mad host looks for something to attack. */
    public static final double MADNESS_REACH = 8;

    /** Wasting: Vulnerable's amplifier (-1: none); each step is more damage taken from everything. */
    public static int wasting(int tier) {
        return tier <= 0 ? -1 : Math.min(MAX_TIER, tier) - 1;
    }

    /** Lethargy: Slowness's amplifier (-1: none). */
    public static int lethargy(int tier) {
        return tier <= 0 ? -1 : Math.min(MAX_TIER, tier) - 1;
    }

    // --- ways to spread ------------------------------------------------------------------------------

    /** Air: the reach of a host's breath, blocks. */
    public static double airReach(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 2.5, 3.5, 4.5}[Math.min(MAX_TIER, tier)];
    }

    /** Air: the chance each creature in reach catches it, each second. */
    public static double airChance(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.12, 0.2, 0.3}[Math.min(MAX_TIER, tier)];
    }

    /** Touch: the chance a blow passes it on, either way between host and the other. */
    public static double touchChance(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.5, 0.75, 1.0}[Math.min(MAX_TIER, tier)];
    }

    /** Touch: brushing past, within this many blocks. */
    public static final double TOUCH_REACH = 1.5;

    /** Touch: the chance a creature brushing a host catches it, each second. */
    public static double brushChance(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.15, 0.25, 0.35}[Math.min(MAX_TIER, tier)];
    }

    /** Water: while a host is wet, the reach to other wet creatures. */
    public static double waterReach(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 5, 7, 9}[Math.min(MAX_TIER, tier)];
    }

    public static double waterChance(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.2, 0.3, 0.4}[Math.min(MAX_TIER, tier)];
    }

    /** Blood: when a host is wounded, the reach of the spatter. It dies: one block more, and everything in it catches it. */
    public static double bloodReach(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 2, 3, 4}[Math.min(MAX_TIER, tier)];
    }

    public static double bloodChance(int tier) {
        return tier <= 0 ? 0 : new double[] {0, 0.3, 0.45, 0.6}[Math.min(MAX_TIER, tier)];
    }

    /** A chance with the pandemic and the dormant stage taken into account. */
    public static double chance(double base, boolean pandemic, boolean asleep) {
        double c = base * (pandemic ? PANDEMIC_CHANCE : 1) * (asleep ? DORMANT_SPREAD : 1);
        return Math.max(0, Math.min(1, c));
    }

    public static double reach(double base, boolean pandemic) {
        return base <= 0 ? 0 : base + (pandemic ? PANDEMIC_REACH : 0);
    }

    // --- who can catch it ----------------------------------------------------------------------------

    /** What a would-be host is, as far as the plague cares. */
    public enum Kind {
        /** Any other creature: it can always catch it. */
        CREATURE,
        /** A boss: it catches it, suffers less and never goes mad. */
        BOSS,
        /** A player other than the strain's owner. */
        PLAYER,
        /** A villager, trader or other townsfolk. */
        VILLAGER,
        /** Another player's pet, mount or thrall: theirs to lose, so it counts as a player would. */
        OWNED,
        /** The owner, their allies, pets, thralls and servants. */
        FRIEND,
        /** Not alive in the way that matters (an armour stand). */
        UNLIVING
    }

    /**
     * Whether a creature of this kind may catch a strain.
     *
     * @param people the {@code relicforgeContagionPeople} game rule: off (the default), players and villagers never do
     * @param pvp    for a player (or another player's pet), whether the owner may harm that player at all (PvP, teams)
     */
    public static boolean mayCatch(Kind kind, boolean people, boolean pvp) {
        return switch (kind) {
            case CREATURE, BOSS -> true;
            case PLAYER, OWNED -> people && pvp;
            case VILLAGER -> people;
            case FRIEND, UNLIVING -> false;
        };
    }
}
