package com.jams.relicforge.core.infected;

/**
 * Which Bloomed a body is: strain, stage (1 Turned, 2 Rooted, 3 Fruiting) and city biome (0 overgrown, 1 ashen). It rides
 * in the top byte of the body's seed, so a horde agent, the entity it becomes and every client that draws either build
 * the same body from the seed alone. A top byte of 0 is a seed made before kinds were stamped: it reads as a Turned
 * Dweller of the overgrown city.
 */
public record BloomKind(BloomStrain strain, int stage, int biome) {
    public static final String[] BIOMES = {"overgrown", "ashen"};
    private static final int SHIFT = 56;

    public BloomKind {
        stage = Math.max(1, Math.min(3, stage));
        biome = Math.max(0, Math.min(BIOMES.length - 1, biome));
    }

    /** {@code seed} with this kind in its top byte (the rest of it kept). */
    public long stamp(long seed) {
        long code = 1 + strain.ordinal() * 6L + (stage - 1) * 2L + biome;
        return (seed & ~(0xFFL << SHIFT)) | (code << SHIFT);
    }

    /** The kind stamped on a seed. */
    public static BloomKind of(long seed) {
        int code = (int) ((seed >>> SHIFT) & 0xFF) - 1;
        BloomStrain[] all = BloomStrain.values();
        if (code < 0 || code >= all.length * 6) return new BloomKind(BloomStrain.DWELLER, 1, 0);
        return new BloomKind(all[code / 6], code % 6 / 2 + 1, code % 2);
    }

    public String biomeId() {
        return BIOMES[biome];
    }

    /** The key of its recipe: "dweller2_ashen". */
    public String key() {
        return strain.key + stage + "_" + biomeId();
    }
}
