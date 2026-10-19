package com.jams.relicforge.core.swarm;

import java.util.List;
import java.util.Locale;

/**
 * What a swarm eats (the Swarm cornerstone, idea 13). Every kill feeds it; out in the world, an idle cloud grazes the
 * blocks of its kind (flowers, ore, glowing things). What it ate since its last queen decides the trait the next queen
 * is raised with ({@link #traits}).
 */
public enum Food {
    /** Kills: anything its bearer or the swarm itself kills. */
    FLESH(2, List.of(Trait.VENOM, Trait.FURY)),
    /** Flowers and blossoms. */
    BLOOM(1, List.of(Trait.SPEED, Trait.FECUND)),
    /** Ore, eaten down to the stone around it. */
    ORE(2, List.of(Trait.ARMOUR)),
    /** Glowing things: glow lichen, glow berries, shroomlight, amethyst buds. */
    GLOW(1, List.of(Trait.LIGHT));

    /** Motes one bite of it grows (before the favourite-food bonus and the colony's traits). */
    public final int motes;
    /** The traits a queen raised mostly on it may carry, one picked by her seed. */
    public final List<Trait> traits;

    Food(int motes, List<Trait> traits) {
        this.motes = motes;
        this.traits = traits;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Food byId(String id) {
        for (Food f : values()) if (f.id().equals(id)) return f;
        return null;
    }
}
