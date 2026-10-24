package com.jams.relicforge.core.warband;

/**
 * A soldier's rank (core.warband.Roster), from its experience: each rank above recruit gives it more health and a
 * harder blow.
 */
public enum Rank {
    RECRUIT(0), SOLDIER(40), VETERAN(120), CAPTAIN(300);

    /** Per rank above recruit: health and damage. */
    public static final double HEALTH_PER_RANK = 0.2, DAMAGE_PER_RANK = 0.15;
    /** Experience for a kill, a boss kill, a blow landed. */
    public static final int KILL_XP = 10, BOSS_XP = 100, HIT_XP = 1;

    private final int xp;

    Rank(int xp) {
        this.xp = xp;
    }

    public int xp() {
        return xp;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Rank of(int xp) {
        Rank r = RECRUIT;
        for (Rank k : values()) if (xp >= k.xp) r = k;
        return r;
    }

    /** The next rank, or null at captain. */
    public Rank next() {
        return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
    }

    public double health() {
        return 1 + HEALTH_PER_RANK * ordinal();
    }

    public double damage() {
        return 1 + DAMAGE_PER_RANK * ordinal();
    }
}
