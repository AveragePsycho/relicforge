package com.jams.relicforge.core.transmute;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * What the ground under a transmutation is made of (Transmutation, the cornerstone of 2026-10-19). Equivalent
 * exchange: a circle can only make what it takes, so the ground decides what a shape is and how it bites. Stone is
 * the plain case; metal ore makes blades, sand runs into glass shards, ice chills, wood snares, nether rock burns,
 * crystal rings and earth heaves. Flesh is never underfoot: only the exchange motif spends an enemy's blood as
 * material.
 *
 * <p>Pure: the Minecraft side passes a block's id and the tags it carries and gets the family back
 * ({@link #classify}).
 *
 * @param power how hard its shapes hit, times the relic's hit
 * @param rgb   its colour on the panel and in the circle's glow
 */
public enum Ground {
    STONE(1.0, 0x9A968E),
    EARTH(0.8, 0x8B5A2B),
    SAND(0.9, 0xE8D9A0),
    METAL(1.4, 0xC9CED6),
    ICE(0.9, 0xBDEBFF),
    WOOD(0.75, 0x9C6B3C),
    NETHER(1.0, 0xC2452F),
    CRYSTAL(1.1, 0xC59BFF),
    FLESH(1.2, 0x9E1B2A);

    public final double power;
    public final int rgb;

    Ground(double power, int rgb) {
        this.power = power;
        this.rgb = rgb;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Ground> byId(String id) {
        for (Ground g : values()) if (g.id().equals(id)) return Optional.of(g);
        return Optional.empty();
    }

    /** Every family the ground itself can be (flesh only ever comes from the exchange motif). */
    public static final java.util.List<Ground> UNDERFOOT = java.util.List.of(STONE, EARTH, SAND, METAL, ICE, WOOD, NETHER, CRYSTAL);

    /**
     * The family of block {@code id} ("minecraft:iron_ore") carrying {@code tags} ("minecraft:logs", "forge:ores").
     * Anything solid it doesn't recognise is stone.
     */
    public static Ground classify(String id, Set<String> tags) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (tags.contains("forge:ores") || tags.contains("c:ores") || path.endsWith("_ore") || path.startsWith("raw_")
                || path.equals("ancient_debris") || tags.contains("forge:storage_blocks/iron") || path.equals("iron_block")
                || path.equals("copper_block") || path.equals("gold_block")) return METAL;
        if (tags.contains("minecraft:base_stone_nether") || tags.contains("minecraft:nylium") || path.contains("netherrack")
                || path.startsWith("soul_") || path.equals("magma_block") || path.contains("basalt") || path.contains("blackstone")
                || path.contains("nether_brick") || path.contains("wart_block")) return NETHER;
        if (tags.contains("minecraft:ice") || path.endsWith("ice") || path.equals("snow_block")) return ICE;
        if (tags.contains("minecraft:sand") || path.endsWith("sand") || path.contains("sandstone")) return SAND;
        if (tags.contains("minecraft:logs") || tags.contains("minecraft:planks") || path.endsWith("_log") || path.endsWith("_wood")
                || path.endsWith("planks") || path.endsWith("_stem") || path.endsWith("_hyphae")) return WOOD;
        if (path.contains("amethyst") || path.contains("quartz") || path.equals("glowstone") || path.contains("prismarine")
                || path.contains("crystal")) return CRYSTAL;
        if (tags.contains("minecraft:dirt") || path.contains("dirt") || path.equals("grass_block") || path.contains("mud")
                || path.equals("clay") || path.equals("gravel") || path.equals("moss_block") || path.equals("podzol")
                || path.equals("mycelium")) return EARTH;
        return STONE;
    }

    /**
     * What a shape is made of when the ground is {@code id}: its own block, except that sand runs into glass (it
     * would only fall out of a wall) and anything else that falls is made firm. Empty: the block itself.
     *
     * @param falls whether the block falls when nothing holds it up (sand, gravel, concrete powder)
     */
    public static String madeAs(String id, Ground ground, boolean falls) {
        if (ground == SAND) return id.contains("red_sand") ? "minecraft:orange_stained_glass" : "minecraft:glass";
        if (!falls) return "";
        return ground == EARTH ? "minecraft:coarse_dirt" : "minecraft:stone";
    }
}
