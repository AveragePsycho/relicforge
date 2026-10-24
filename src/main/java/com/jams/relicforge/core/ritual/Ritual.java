package com.jams.relicforge.core.ritual;

import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rituals a Ritualist relic can learn (cornerstone 32, core.rite.RitualistRite): each needs lit candles in its
 * circle, a time of day, and offerings laid inside it (item ids, each worth so much; better offerings make it stronger).
 * Pure.
 */
public enum Ritual {
    /** Fire Resistance and Strength for everyone who performed it. */
    KINDLING(Rarity.RARE, Window.ANY, 2, offer("minecraft:coal", 0.15, "minecraft:charcoal", 0.15, "minecraft:blaze_powder", 0.5, "minecraft:blaze_rod", 0.8)),
    /** Everyone who performed it is healed whole, cleansed and mends for a while. */
    MENDING(Rarity.RARE, Window.DAY, 3, offer("minecraft:glistering_melon_slice", 0.4, "minecraft:golden_carrot", 0.3, "minecraft:golden_apple", 1.0,
            "minecraft:honey_bottle", 0.2)),
    /** Crops round the circle ripen. */
    BOUNTY(Rarity.RARE, Window.DAWN, 2, offer("minecraft:bone_meal", 0.1, "minecraft:wheat_seeds", 0.05, "minecraft:wheat", 0.1, "minecraft:hay_block", 0.6)),
    /** No monster rises round the circle for a while. */
    WARDING_LIGHT(Rarity.RARE, Window.NIGHT, 4, offer("minecraft:torch", 0.05, "minecraft:glowstone_dust", 0.2, "minecraft:glowstone", 0.7,
            "minecraft:sea_lantern", 0.9)),
    /** Rain over the land for a day. */
    RAIN_CALL(Rarity.FABLED, Window.ANY, 4, offer("minecraft:kelp", 0.05, "minecraft:prismarine_shard", 0.3, "minecraft:prismarine_crystals", 0.4,
            "minecraft:heart_of_the_sea", 2.0)),
    /** A curse on every monster round the circle (Blight twice as long). */
    HEX(Rarity.FABLED, Window.NIGHT, 5, offer("minecraft:spider_eye", 0.15, "minecraft:fermented_spider_eye", 0.4, "minecraft:rotten_flesh", 0.05,
            "minecraft:wither_rose", 1.2)),
    /** An iron guardian bound to the circle for a day. */
    GUARDIAN(Rarity.FABLED, Window.DUSK, 6, offer("minecraft:iron_ingot", 0.15, "minecraft:iron_block", 1.0, "minecraft:carved_pumpkin", 0.3,
            "minecraft:poppy", 0.05)),
    /** The land round the circle becomes another biome for a day. */
    GREAT_RITE(Rarity.MYTHIC, Window.MIDNIGHT, 8, offer("minecraft:ender_eye", 0.3, "minecraft:diamond_block", 1.0, "minecraft:nether_star", 2.0,
            "minecraft:echo_shard", 0.4));

    private final Rarity tier;
    private final Window window;
    private final int candles;
    private final Map<String, Double> offerings;

    Ritual(Rarity tier, Window window, int candles, Map<String, Double> offerings) {
        this.tier = tier;
        this.window = window;
        this.candles = candles;
        this.offerings = offerings;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Rarity tier() {
        return tier;
    }

    public Window window() {
        return window;
    }

    /** Lit candles it needs in its circle. */
    public int candles() {
        return candles;
    }

    /** Item id to what one is worth. */
    public Map<String, Double> offerings() {
        return offerings;
    }

    public static Ritual byId(String id) {
        for (Ritual r : values()) if (r.id().equals(id)) return r;
        return null;
    }

    /** Rituals a relic of {@code rarity} can know at all. */
    public static List<Ritual> within(Rarity rarity) {
        return java.util.Arrays.stream(values()).filter(r -> rarity.ordinal() >= r.tier.ordinal()).toList();
    }

    private static Map<String, Double> offer(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return java.util.Collections.unmodifiableMap(m);
    }

    /** When in the day a ritual can be performed (day time, 0-23999). */
    public enum Window {
        ANY(0, 24000), DAY(0, 12000), DUSK(11500, 13500), NIGHT(13000, 23000), MIDNIGHT(17000, 19000), DAWN(22500, 25000);

        private final int from, to;

        Window(int from, int to) {
            this.from = from;
            this.to = to;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public boolean open(long dayTime) {
            long t = Math.floorMod(dayTime, 24000);
            return t >= from && t < to || to > 24000 && t < to - 24000;
        }
    }
}
