package com.jams.relicforge.core.rune.works;

/**
 * The stone a writ-language glyph is cut on (design automation/writ-language, "Stones: tiers and quirks"): each vanilla
 * stone family has its own grain (what it's good for) and complication (the rule it bends). Read from the block's id;
 * any block not listed cuts as plain stone. Pure.
 */
public enum WritStone {
    PLAIN, MOSSY, ANDESITE, GRANITE, DIORITE, BRICKS, MUD, SANDSTONE, TUFF, CALCITE, NETHERRACK, DEEPSLATE, COPPER, WEATHERED_COPPER,
    NETHER_BRICKS, BLACKSTONE, BASALT, RED_NETHER_BRICKS, QUARTZ, DRIPSTONE, AMETHYST, PRISMARINE, DARK_PRISMARINE, GILDED, OBSIDIAN, MAGMA,
    END_STONE, PURPUR, CRYING_OBSIDIAN, NETHERITE, SCULK, ICE;

    /** Steps a cycle past which a glyph cracks on plain stone, and how much water or ice beside its block raises that. */
    public static final int CRACK = 8, COOLED = 4;
    /** Steps a cycle past which a glyph glows white. */
    public static final int GLOW = 4;
    /** A crack limit that's never reached: the stone never cracks. */
    public static final int NEVER = Integer.MAX_VALUE;

    /** The stone a block cuts as, from its id ("minecraft:polished_andesite"). */
    public static WritStone of(String blockId) {
        if (blockId == null) return PLAIN;
        String p = blockId.substring(blockId.indexOf(':') + 1);
        if (p.endsWith("_ore") || p.contains("_ore_")) return PLAIN;
        if (p.equals("gilded_blackstone")) return GILDED;
        if (p.equals("crying_obsidian")) return CRYING_OBSIDIAN;
        if (p.equals("obsidian")) return OBSIDIAN;
        if (p.equals("magma_block")) return MAGMA;
        if (p.equals("netherite_block")) return NETHERITE;
        if (p.equals("sculk")) return SCULK;
        if (p.equals("ice") || p.equals("packed_ice") || p.equals("blue_ice")) return ICE;
        if (p.equals("red_nether_bricks")) return RED_NETHER_BRICKS;
        if (p.contains("nether_bricks")) return NETHER_BRICKS;
        if (p.equals("netherrack")) return NETHERRACK;
        if (p.equals("dark_prismarine")) return DARK_PRISMARINE;
        if (p.startsWith("prismarine")) return PRISMARINE;
        if (p.contains("blackstone")) return BLACKSTONE;
        if (p.contains("basalt")) return BASALT;
        if (p.contains("quartz")) return QUARTZ;
        if (p.equals("dripstone_block")) return DRIPSTONE;
        if (p.equals("amethyst_block")) return AMETHYST;
        if (p.startsWith("end_stone")) return END_STONE;
        if (p.startsWith("purpur")) return PURPUR;
        if (p.contains("deepslate")) return DEEPSLATE;
        if (p.contains("sandstone")) return SANDSTONE;
        if (p.contains("tuff")) return TUFF;
        if (p.equals("calcite")) return CALCITE;
        if (p.equals("mud_bricks") || p.equals("packed_mud")) return MUD;
        if (p.equals("bricks")) return BRICKS;
        if (p.contains("andesite")) return ANDESITE;
        if (p.contains("granite")) return GRANITE;
        if (p.contains("diorite")) return DIORITE;
        if (p.startsWith("mossy_")) return MOSSY;
        if (p.contains("copper")) {
            boolean waxed = p.startsWith("waxed_");
            boolean aged = p.contains("exposed") || p.contains("weathered") || p.contains("oxidized");
            return aged && !waxed ? WEATHERED_COPPER : COPPER;
        }
        return PLAIN;
    }

    /** A cracked form ("cracked_stone_bricks"), which cracks under heat 2 steps sooner. */
    public static boolean crackedForm(String blockId) {
        return blockId != null && blockId.contains("cracked_");
    }

    /** A chiseled form, where great glyphs cost half ink. */
    public static boolean chiseledForm(String blockId) {
        return blockId != null && blockId.contains("chiseled_");
    }

    /** Steps a cycle past which a glyph on this stone cracks ({@link #NEVER} if it never does). */
    public int crackAt(boolean crackedForm, boolean cooled) {
        int base = switch (this) {
            case BRICKS, OBSIDIAN, CRYING_OBSIDIAN, NETHERITE -> NEVER;
            case ANDESITE -> 10;
            case SANDSTONE -> 6;
            case QUARTZ -> 4;
            default -> CRACK;
        };
        if (base == NEVER) return NEVER;
        return base - (crackedForm ? 2 : 0) + (cooled ? COOLED : 0);
    }

    /** Heat a stepped glyph here has before its first step (magma starts hot). */
    public int startHeat() {
        return this == MAGMA ? 4 : 0;
    }

    /** Heat carries over to the next cycle (less one) instead of cooling. */
    public boolean carriesHeat() {
        return this == NETHER_BRICKS || this == RED_NETHER_BRICKS;
    }

    /** Each cycle a glyph here passes its heat to the cell below. */
    public boolean drips() {
        return this == DRIPSTONE;
    }

    /** Heat spreads between touching cells of this stone. */
    public boolean spreads() {
        return this == COPPER || this == WEATHERED_COPPER;
    }

    /** Stone-family blocks, whose glyphs an Earth writ cuts for no ink. */
    public boolean stoneFamily() {
        return switch (this) {
            case PLAIN, MOSSY, ANDESITE, GRANITE, DIORITE, DEEPSLATE, TUFF, CALCITE, SANDSTONE, BASALT, BLACKSTONE, DRIPSTONE -> true;
            default -> false;
        };
    }

    /**
     * Chill a blank cell here gives a flask carried over it (design automation/writ-language, "Coil gamification"): cold
     * stone twice as much, nether stone none.
     */
    public int chill() {
        return switch (this) {
            case ICE, PRISMARINE, DARK_PRISMARINE, DEEPSLATE -> 2;
            case NETHERRACK, MAGMA, BLACKSTONE, GILDED, NETHER_BRICKS, RED_NETHER_BRICKS, BASALT -> 0;
            default -> 1;
        };
    }

    /** Never cracks or gutters, and only the work's crew can scrape it. */
    public boolean everlasting() {
        return this == OBSIDIAN || this == CRYING_OBSIDIAN;
    }
}
