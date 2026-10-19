package com.jams.relicforge.core.grove;

import java.util.Locale;

/**
 * Which wild seed a place gives a Grove relic (cutting its plants, or slaying its creatures, finds it): one species per
 * kind of place, read from the dimension and the biome's id so modded biomes land somewhere sensible too. The Blight
 * gives its own seed wherever a blighted creature falls ({@link #BLIGHT}).
 */
public final class WildSeeds {
    private WildSeeds() {}

    /** Off a blighted creature, anywhere. */
    public static final String BLIGHT = Species.CHITIN.id();

    /** Chance cutting a plant block finds the place's seed (when the library lacks it). */
    public static final double CUT_CHANCE = 0.12;
    /** Chance a slain creature drops the place's seed (when the library lacks it); a blighted one, the Blight's. */
    public static final double SLAY_CHANCE = 0.08, BLIGHT_SLAY_CHANCE = 0.25;

    /**
     * The species a place gives.
     *
     * @param dimension the dimension's id ("minecraft:overworld", "relicforge:backrooms", ...)
     * @param biome     the biome's id
     */
    public static String of(String dimension, String biome) {
        String d = dimension == null ? "" : dimension.toLowerCase(Locale.ROOT);
        String b = biome == null ? "" : biome.toLowerCase(Locale.ROOT);
        if (d.equals("minecraft:the_nether") || has(b, "nether", "crimson", "warped", "basalt", "soul_sand")) return Species.EMBER.id();
        if (d.equals("minecraft:the_end") || has(b, "end_", "the_end")) return Species.CHORUS.id();
        if (d.startsWith("relicforge:")) {
            String path = d.substring("relicforge:".length());
            if (path.equals("annex") || path.contains("blight")) return BLIGHT;
            if (path.equals("abyss")) return Species.KELP.id();
            // The Backrooms and its levels, and the mod's other made places: the hum of the lights.
            return Species.LAMP.id();
        }
        if (has(b, "desert", "badlands", "mesa", "dune", "dripstone")) return Species.CACTUS.id();
        if (has(b, "snow", "frozen", "ice", "glacier", "tundra", "peaks", "slopes", ":grove")) return Species.FROST.id();
        if (has(b, "jungle", "bamboo", "lush", "rainforest")) return Species.SNARE.id();
        if (has(b, "swamp", "mangrove", "marsh", "bog", "fen")) return Species.BOG.id();
        if (has(b, "mushroom", "dark_forest", "roofed", "fungal")) return Species.SPORE.id();
        if (has(b, "ocean", "river", "beach", "shore", "coast", "lake", "reef")) return Species.KELP.id();
        if (has(b, "savanna", "windswept", "shrubland", "steppe")) return Species.SPITTER.id();
        if (has(b, "forest", "birch", "taiga", "cherry", "woods")) return Species.WARD_OAK.id();
        if (has(b, "plains", "meadow", "sunflower", "flower", "field", "prairie")) return Species.MEND.id();
        return Species.THORN.id();
    }

    private static boolean has(String s, String... parts) {
        for (String p : parts) if (s.contains(p)) return true;
        return false;
    }
}
