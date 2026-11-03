package com.jams.relicforge.core.stats;

/**
 * The XP balancing pass (Jams 2026-10-29, all A; doc "XP balancing pass"): measured on the playtest server, the first
 * hours paid next to nothing and bosses, Effigy Mutants and Tenders then paid ten levels at a time. Small things now pay
 * a little from the start, and a boss pays in levels at the level you're at: in full up to its range, fading past it, a
 * repeat kill half. Pure rules; the hooks are stats.StatEvents, blight.BlightRewards, blight.HegemonRewards and the
 * advancement listener in stats.StatService.
 */
public final class XpRules {
    private XpRules() {}

    /** Past a source's range its pay falls by this a level... */
    public static final double FADE = 0.9;
    /** ...down to this share. */
    public static final double FLOOR = 0.2;
    /** A boss kind killed before (since the last New Leaf) pays this share. */
    public static final double REPEAT = 0.5;

    /** X1: a vanilla hostile's base pay, plus a quarter of its level; full up to {@link #VANILLA_RANGE}. */
    public static final int VANILLA_BASE = 6, VANILLA_RANGE = 25;
    /** X5: a Facsimile's pay, full up to {@link #FACSIMILE_RANGE}. */
    public static final int FACSIMILE = Assimilation.FACSIMILE, FACSIMILE_RANGE = 20;
    /** X6: a Tender pays 5 + its strain, full up to {@link #TENDER_RANGE}. */
    public static final int TENDER_BASE = 5, TENDER_RANGE = 40;
    /** X3: the first kill of each hostile kind, in levels. */
    public static final double BESTIARY = 0.2;
    /** X2: an advancement, in levels, by frame. */
    public static final double TASK = 0.1, GOAL = 0.2, CHALLENGE = 0.4;

    /** Death (Jams 2026-11-03): a death takes this share of the way made toward the next level. Never a level. */
    public static final double DEATH_SHARE = 0.10;
    /** Past {@link Assimilation#MAX_LEVEL}, Paragon levels come every this much XP (core.blight.HiveGrowth). */
    public static final long PARAGON_XP = 40_000;

    /**
     * The XP a death takes from a player holding {@code xp}: {@link #DEATH_SHARE} of what they have earned since their
     * current level (past 60, since their last Paragon level), so they never drop a level and it stings most just
     * before the next one. Repeated deaths take less each time.
     */
    public static long deathLoss(long xp) {
        if (xp <= 0) return 0;
        long cap = Assimilation.totalFor(Assimilation.MAX_LEVEL);
        long since = xp >= cap ? (xp - cap) % PARAGON_XP : xp - Assimilation.totalFor(Assimilation.levelFor(xp));
        return (long) Math.floor(Math.max(0, since) * DEATH_SHARE);
    }

    /** X4: what a boss pays, in levels at the killer's level, and the level it pays in full up to. */
    public enum Boss {
        HIVE_LORD(0.4, 30), HOLD_WARDEN(0.5, 35), MUTANT(1.5, 25), DEPARTMENT_HEAD(1, 30), LEVIATHAN(2, 35),
        SOVEREIGN(1.5, 40), HEGEMON(3, 50), REFLECTION(3, Assimilation.MAX_LEVEL);

        public final double levels;
        public final int range;

        Boss(double levels, int range) {
            this.levels = levels;
            this.range = range;
        }

        /** What this boss pays a player at {@code level}; {@code repeat} when they've killed one of its kind before. */
        public long pay(int level, boolean repeat) {
            return Math.max(1, Math.round(levels * levelCost(level) * fade(level, range) * (repeat ? REPEAT : 1)));
        }
    }

    /** XP from {@code level} to the next (at the cap, the last level's cost, so a level 60 still earns toward Paragon). */
    public static long levelCost(int level) {
        int l = Math.max(1, Math.min(Assimilation.MAX_LEVEL - 1, level));
        return Assimilation.totalFor(l + 1) - Assimilation.totalFor(l);
    }

    /** 1 up to {@code range}, then {@link #FADE} a level, never under {@link #FLOOR}. */
    public static double fade(int level, int range) {
        if (level <= range) return 1;
        return Math.max(FLOOR, Math.pow(FADE, level - range));
    }

    /** A vanilla hostile at {@code mobLevel} killed by a player at {@code level}. */
    public static long vanilla(int mobLevel, int level) {
        return Math.round((VANILLA_BASE + Math.max(0, mobLevel) / 4.0) * fade(level, VANILLA_RANGE));
    }

    /** A Facsimile killed by a player at {@code level}. */
    public static long facsimile(int level) {
        return Math.round(FACSIMILE * fade(level, FACSIMILE_RANGE));
    }

    /** A Tender of {@code strain} killed by a player at {@code level}. */
    public static long tender(int strain, int level) {
        return Math.round((TENDER_BASE + Math.max(0, strain)) * fade(level, TENDER_RANGE));
    }

    /** The first kill of a hostile kind, at {@code level}. */
    public static long bestiary(int level) {
        return Math.round(BESTIARY * levelCost(level));
    }

    /** An advancement of {@code frame} ("task", "goal" or "challenge") earned at {@code level}. */
    public static long advancement(String frame, int level) {
        double share = "challenge".equals(frame) ? CHALLENGE : "goal".equals(frame) ? GOAL : TASK;
        return Math.round(share * levelCost(level));
    }

    /** Advancements that pay nothing: recipes, and the level ones (levelling must not pay for more levelling). */
    public static boolean advancementPays(String id) {
        if (id == null || !id.startsWith("relicforge:")) return false;
        String path = id.substring("relicforge:".length());
        return !path.startsWith("recipes/") && !path.startsWith("relics/level_") && !path.equals("relics/paragon");
    }
}
