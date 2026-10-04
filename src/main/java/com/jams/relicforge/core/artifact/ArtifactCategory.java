package com.jams.relicforge.core.artifact;

import java.util.Locale;

/** The four kinds of artifact (depth pass, step 3): worn armour, weapons, tools and trinkets. */
public enum ArtifactCategory {
    ARMOR(35), WEAPON(30), TOOL(15), TRINKET(20);

    /** How often a drop is this category. */
    public final int weight;

    ArtifactCategory(int weight) {
        this.weight = weight;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ArtifactCategory byId(String id) {
        for (ArtifactCategory c : values()) if (c.id().equals(id)) return c;
        return null;
    }
}
