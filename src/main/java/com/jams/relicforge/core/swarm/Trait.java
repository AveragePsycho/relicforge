package com.jams.relicforge.core.swarm;

import java.util.Locale;

/**
 * A queen's trait (the Swarm cornerstone): the reigning queen's traits shape the whole swarm. Each runs 1 to
 * {@link #MAX_LEVEL}; crossing two queens that share one raises it a level.
 */
public enum Trait {
    /** Stings poison, and hurt a little more. */
    VENOM,
    /** Fewer motes die stinging; the shield holds more; scattered, blows cost fewer motes. */
    ARMOUR,
    /** The cloud flies faster and stings more often. */
    SPEED,
    /** Stung creatures glow; the spear flies farther; the cloud lights where it is. */
    LIGHT,
    /** Stings hit harder. */
    FURY,
    /** Food grows more motes, and the colony recovers faster on its own. */
    FECUND;

    public static final int MAX_LEVEL = 3;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Trait byId(String id) {
        for (Trait t : values()) if (t.id().equals(id)) return t;
        return null;
    }
}
