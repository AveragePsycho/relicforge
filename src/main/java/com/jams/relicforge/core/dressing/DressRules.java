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
    public static final int[] MAX_FEATURES = {0, 4, 8, 12};
    /** Most film faces one section may hold. */
    public static final int[] MAX_FILM = {0, 20, 40, 60};
    /** How far (blocks, by steps over air) one anchor's film patch reaches, and how many faces it may cover. */
    static final int[] PATCH_REACH = {0, 1, 2, 3};
    static final int[] PATCH_FACES = {0, 3, 6, 10};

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
        };
    }

    /** Curtains outside metro and sewers only hang in doorways. */
    static boolean curtainsAnywhere(CitySite site) {
        return kind(site) == Kind.UNDERGROUND;
    }
}
