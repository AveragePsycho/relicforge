package com.jams.relicforge.core.stats;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Variant Assimilation: the player level (the depth pass, step 2). Its own XP, apart from vanilla
 * experience (that stays for enchanting). Each level gives attribute points; dying costs nothing.
 *
 * <p>XP comes from what the mod is about: relic bearers (more for rarer relics and elites),
 * Facsimiles and the Mutant, feeding relics at the altar, discovering axis entries (the first time
 * each turns up in your core), and, once the workshop exists, forging.
 */
public final class Assimilation {
    private Assimilation() {}

    public static final int MAX_LEVEL = 60;
    public static final int POINTS_PER_LEVEL = 3;

    // Rewards.
    public static final int FACSIMILE = 120;
    public static final int MUTANT = 2500;
    /** Audit 2026-10-25 (P1): the Abyss's Leviathan pays as a Department Head does. */
    public static final int LEVIATHAN = MUTANT;
    /** The Transcendence Trial's Reflection: twice a Head. */
    public static final int REFLECTION = MUTANT * 2;
    public static final int DISCOVERY = 15;
    public static final int PER_ALTAR_LEVEL = 15;

    /** Total XP needed to reach {@code level} from level 1: 50 x (level - 1)^1.8. */
    public static long totalFor(int level) {
        if (level <= 1) return 0;
        return Math.round(50 * Math.pow(Math.min(level, MAX_LEVEL) - 1, 1.8));
    }

    /** The level a total XP reaches. */
    public static int levelFor(long xp) {
        int level = 1;
        while (level < MAX_LEVEL && xp >= totalFor(level + 1)) level++;
        return level;
    }

    /** Points earned by reaching {@code level}. */
    public static int pointsAt(int level) {
        return (Math.max(1, Math.min(MAX_LEVEL, level)) - 1) * POINTS_PER_LEVEL;
    }

    /** A relic bearer killed: 20 per relic, doubling with each rarity step; elites half again. */
    public static int bearerKill(List<Rarity> relics, boolean elite) {
        double xp = 0;
        for (Rarity r : relics) xp += 20 * Math.pow(2, r.ordinal());
        return (int) Math.round(xp * (elite ? 1.5 : 1));
    }

    /** Progress through the current level, 0..1. */
    public static double progress(long xp) {
        int level = levelFor(xp);
        if (level >= MAX_LEVEL) return 1;
        long from = totalFor(level), to = totalFor(level + 1);
        return (xp - from) / (double) Math.max(1, to - from);
    }
}
