package com.jams.relicforge.core.dressing;

import com.jams.relicforge.core.city.CitySite;

/**
 * Which growth each kind of building grows, and how much of it a chunk section may hold at each stage (thread G review
 * page, "Performance": caps per section, anchors on a 3-block grid, no spreading simulation).
 */
public final class DressRules {
    private DressRules() {}

    /** Anchor grid step: one candidate anchor per 3x3x3 cell of a section (5x5x5 = 125 per section). */
    public static final int STEP = 3;
    /** Index 0 unused; 1 Turned, 2 Rooted, 3 Fruiting. */
    static final double[] KEEP = {0, 0.22, 0.45, 0.75};
    static final double[] FEATURE = {0, 0.30, 0.42, 0.55};
    /** Most features (non-film growth blocks) one section may hold. */
    public static final int[] MAX_FEATURES = {0, 14, 32, 56};
    /** Most film faces one section may hold (a safety cap; the pattern decides). */
    public static final int[] MAX_FILM = {0, 500, 1100, 1700};

    // Density pass (Jams 2026-12-15: "lacks the density of fungus that was so appealing in the mockups").
    /** Share of floor faces the film covers, by stage (the mockups: 0.22, 0.5, 0.82). */
    static final double[] COVER = {0, 0.22, 0.5, 0.82};
    /** Walls and ceilings take less of it than floors. */
    static final double FLOOR_WEIGHT = 0.85, WALL_WEIGHT = 1.1, CEILING_WEIGHT = 0.5;
    /** Wall film thins by this much a block up from the floor. */
    static final double RISE_FALLOFF = 0.13;
    /** Chance a wall cell grows a shelf (bracket, or gill tier underground), by stage. */
    static final double[] WALL_RATE = {0, 0.008, 0.022, 0.04};
    /** Big pieces (sacs, stalks, nests) a section may hold. */
    static final int[] MAX_HEROES = {0, 1, 2, 3};
    /** Colony centres: one candidate per this many blocks each way, kept by stage. */
    static final int COLONY_STEP = 6;
    static final double[] COLONY_KEEP = {0, 0.35, 0.6, 0.85};
    /** Growths per colony and how far (blocks, over air) a colony spreads. */
    static final int[] COLONY_MIN = {0, 1, 3, 5};
    static final int[] COLONY_MAX = {0, 2, 5, 9};
    static final int[] COLONY_REACH = {0, 2, 3, 3};
    /** Film round a colony: how far the thickening reaches and how much it adds to the cover. */
    static final double COLONY_FILM_REACH = 5.0, COLONY_FILM_BOOST = 0.45;

    // v3 (Jams V4 A, 2026-12-15): big pieces only where a room opens up, traps by doorways and in room middles.
    /** Hall candidates: one per this many blocks each way of a section's floor. */
    public static final int HALL_STEP = 4;
    /** Clear floor a big piece needs round it: (2 * HALL_CLEAR + 1) square. */
    public static final int HALL_CLEAR = 2;
    /** Headroom a big piece needs over its floor. */
    public static final int HALL_HEADROOM = 4;
    /** Chance a hall candidate grows a big piece, by stage. */
    static final double[] HALL_KEEP = {0, 0.30, 0.55, 0.75};
    /** Big hall pieces (towering caps, pillars, lanterns, stands placed by the hall pass) a section may hold. */
    public static final int[] MAX_HALL = {0, 1, 3, 5};
    /** Big pieces keep this far apart (blocks, each way). */
    public static final int HALL_SPACING = 4;
    /** Traps a section may hold, and the chance a room middle or a doorway gets one, by stage. */
    public static final int[] MAX_TRAPS = {0, 1, 2, 4};
    static final double[] TRAP_RATE = {0, 0.05, 0.12, 0.22};
    static final double[] TRIP_RATE = {0, 0.08, 0.18, 0.30};
    /** Tallest stipe pillar. */
    public static final int PILLAR_MAX = 8;

    /** Rooted and Fruiting growth start this far into a city (blocks from its edge): sooner than the Bloomed's stages. */
    public static final double ROOTED_FROM = 24, FRUITING_FROM = 80;

    /** The dressing stage for a spot {@code edge} blocks into a city; {@code roll} in [0, 1) nudges a few a stage off. */
    public static int stage(double edge, double roll) {
        int base = edge < ROOTED_FROM ? 1 : edge < FRUITING_FROM ? 2 : 3;
        if (roll < 0.10) return Math.max(1, base - 1);
        if (roll > 0.90) return Math.min(3, base + 1);
        return base;
    }

    enum Kind { DWELLING, HOSPITAL, INDUSTRIAL, MILITARY, UNDERGROUND }

    static Kind kind(CitySite s) {
        return switch (s) {
            case HOSPITAL -> Kind.HOSPITAL;
            case INDUSTRIAL -> Kind.INDUSTRIAL;
            case MILITARY -> Kind.MILITARY;
            case METRO, SEWER -> Kind.UNDERGROUND;
            default -> Kind.DWELLING;
        };
    }

    /** Weight of {@code g} at this site and stage (0: never). */
    public static int weight(CitySite site, int stage, Growth g) {
        Kind k = kind(site);
        boolean rooted = stage >= 2;
        return switch (g) {
            case FILM -> 0;
            case CAPS -> k == Kind.INDUSTRIAL ? 2 : k == Kind.DWELLING ? 3 : k == Kind.UNDERGROUND ? 2 : 1;
            case NEST -> k == Kind.INDUSTRIAL || k == Kind.UNDERGROUND ? 1 : 2;
            case BRACKET -> k == Kind.DWELLING ? 4 : k == Kind.MILITARY ? 3 : 1;
            case CURTAIN -> !rooted ? 0 : k == Kind.UNDERGROUND ? 4 : 1;
            case SAC -> !rooted ? 0 : k == Kind.HOSPITAL ? 4 : stage >= 3 ? 1 : 0;
            case PUFFBALL -> !rooted ? 0 : k == Kind.MILITARY ? 4 : 0;
            case STALK -> !rooted ? 0 : k == Kind.INDUSTRIAL ? 4 : 0;
            case GILLS -> !rooted ? 0 : k == Kind.UNDERGROUND ? 4 : 0;
            case MOUND -> 2;
            case CAP_STAND -> k == Kind.INDUSTRIAL ? 0 : 1;
            case VEIL -> !rooted ? 0 : k == Kind.UNDERGROUND ? 2 : 1;
            case TOWERING_CAP, STIPE_PILLAR, LANTERNS, TRIPSTRAND, SPORE_MINE, SNARE_MAT, CRIER_CAP -> 0;   // hall pass
        };
    }

    /** Curtains outside metro and sewers only hang in doorways. */
    static boolean curtainsAnywhere(CitySite site) {
        return kind(site) == Kind.UNDERGROUND;
    }
}
