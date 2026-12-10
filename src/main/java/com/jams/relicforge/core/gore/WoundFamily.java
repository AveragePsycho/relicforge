package com.jams.relicforge.core.gore;

/**
 * What kind of hurt a limb took, which decides how it looks and what its worst stage does (design: "Gore and
 * destructible bodies", damage families). Damage types join a family by the damage type tag
 * {@code relicforge:wound/<family>}; anything untagged falls back on {@link #guess}. Kept to 16 values: a family
 * is 4 bits of a limb's packed state ({@link LimbState}).
 */
public enum WoundFamily {
    NONE, CUT, CRUSH, PIERCE, BURN, FREEZE, SHOCK, CORRODE, BLAST,
    /** Strange: the limb is erased, a dark outline left for a moment. */
    VOID,
    /** Strange: sliced along a clean plane, the piece slides off. */
    SPATIAL,
    /** Strange: sprouts grow on the limb. */
    VERDANT,
    /** Strange: hurts the head only and never the flesh (psychic, gaze). */
    MIND,
    /** Strange: bleeding wounds that run twice as fast (hemorrhage, fever). */
    BLEED;

    private static final WoundFamily[] ALL = values();

    public static WoundFamily of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : NONE;
    }

    /** Whether a blow of this family can take a limb clean off (sever, pulp, erase, slice) once it is Broken. */
    public boolean severs() {
        return this == CUT || this == CRUSH || this == BLAST || this == VOID || this == SPATIAL;
    }

    /** Whether the wound bleeds once it is Broken (burns cauterise; freezing, shock and the mind don't bleed). */
    public boolean bleeds() {
        return this == CUT || this == PIERCE || this == CRUSH || this == BLAST || this == BLEED || this == SPATIAL;
    }

    /** Whether the family ever takes flesh (the mind only dazes). */
    public boolean wounds() {
        return this != NONE && this != MIND;
    }

    /** Lower-case name, as in the tag path. */
    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * The family for an untagged damage type by its id path ("minecraft:arrow" -> "arrow"), or null to leave it
     * untargeted (starving, drowning, magic ticks: no limb).
     */
    public static WoundFamily guess(String path) {
        if (path == null) return null;
        String p = path.toLowerCase(java.util.Locale.ROOT);
        if (p.contains("explosion") || p.contains("firework") || p.contains("blast")) return BLAST;
        if (p.contains("arrow") || p.contains("trident") || p.contains("thorns") || p.contains("sting") || p.contains("pierc")
                || p.contains("spit") || p.contains("cactus") || p.contains("sweet_berry")) return PIERCE;
        if (p.contains("fire") || p.contains("lava") || p.contains("hot_floor") || p.contains("scald") || p.contains("steam")
                || p.contains("radiant") || p.contains("burn")) return BURN;
        if (p.contains("freez") || p.contains("cold") || p.contains("frost")) return FREEZE;
        if (p.contains("lightning") || p.contains("shock")) return SHOCK;
        if (p.contains("corros") || p.contains("acid") || p.contains("chemical") || p.contains("digest") || p.contains("necrot")) return CORRODE;
        if (p.contains("slash") || p.contains("rend") || p.contains("page_turn") || p.contains("sword")) return CUT;
        if (p.contains("void") || p.contains("umbral")) return VOID;
        if (p.contains("spatial")) return SPATIAL;
        if (p.contains("verdant")) return VERDANT;
        if (p.contains("psychic") || p.contains("gaze")) return MIND;
        if (p.contains("hemorrhage") || p.contains("fever")) return BLEED;
        if (p.contains("fall") || p.contains("anvil") || p.contains("falling") || p.contains("cramming") || p.contains("fly_into_wall")
                || p.contains("kinetic") || p.contains("machinery") || p.contains("sonic") || p.contains("mob_attack")
                || p.contains("player_attack") || p.contains("mob_projectile") || p.contains("gale")) return CRUSH;
        return null;
    }
}
