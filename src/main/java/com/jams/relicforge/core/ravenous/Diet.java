package com.jams.relicforge.core.ravenous;

import java.util.List;
import java.util.Locale;

/**
 * What a Ravenous Edge can eat (cornerstone 34, core.rite.RavenousRite), and the branch each kind of meal grows. The
 * Minecraft layer sorts a kill into one of these (ravenous.RavenousService); everything here is pure.
 */
public enum Diet {
    /** Undead: a scythe that drains (part of each blow comes back as health). */
    UNDEAD("scythe"),
    /** Facsimiles: extra edges (each blow cuts a second foe near the first). */
    FACSIMILE("edges"),
    /** Blight: rot that spreads (each blow rots what it hits and what stands by it). */
    BLIGHT("spread"),
    /** Beasts: fangs (each blow bleeds). */
    BEAST("fang"),
    /** Arthropods: barbs (each blow slows). */
    ARTHROPOD("barb"),
    /** Creatures of the water: an undertow (each blow drags what it hits towards you). */
    AQUATIC("undertow"),
    /** Creatures of the Nether: a brand (each blow sets fire). */
    NETHER("brand"),
    /** Creatures of the End: a rift (a blow sometimes throws what it hits a few blocks away). */
    ENDER("rift"),
    /** Illagers: plunder (kills sometimes leave emeralds). */
    ILLAGER("plunder"),
    /** Bosses: a bane, named for the first boss it ate (much harder against that kind, harder against all). */
    BOSS("bane");

    private final String branch;

    Diet(String branch) {
        this.branch = branch;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String branch() {
        return branch;
    }

    public static Diet byId(String id) {
        for (Diet d : values()) if (d.id().equals(id)) return d;
        return null;
    }

    public static final List<Diet> ALL = List.of(values());
}
