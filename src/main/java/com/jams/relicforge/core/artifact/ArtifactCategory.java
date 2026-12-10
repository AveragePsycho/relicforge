package com.jams.relicforge.core.artifact;

import java.util.Locale;

/**
 * The kinds of artifact (depth pass, step 3): worn armour, weapons, tools and trinkets; and (rf322) utility pieces,
 * carried and used for what they do (a key, a lantern, a compass), which never turn up as a random drop: they're forged
 * on purpose, or found where a loot table asks for one.
 */
public enum ArtifactCategory {
    ARMOR(35), WEAPON(30), TOOL(15), TRINKET(20), UTILITY(0),
    /** Assemblies: a forged frame that parts are seated on at the Assembly Bench (a firearm's receiver). Forged on purpose only. */
    FRAME(0);

    /** How often a drop is this category (0: only when asked for). */
    public final int weight;

    ArtifactCategory(int weight) {
        this.weight = weight;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Every category a piece fights or protects with: all but utility (what "any category" means in data). */
    public static java.util.Set<ArtifactCategory> gear() {
        return java.util.EnumSet.of(ARMOR, WEAPON, TOOL, TRINKET);
    }

    public static ArtifactCategory byId(String id) {
        for (ArtifactCategory c : values()) if (c.id().equals(id)) return c;
        return null;
    }
}
