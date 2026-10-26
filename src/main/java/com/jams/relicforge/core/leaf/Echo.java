package com.jams.relicforge.core.leaf;

import java.util.Locale;

/**
 * New Leaf: a small sideways keepsake carried from a page a player turned over. Always on, never a combat number for
 * its holder (the Kin Echoes help other players). One is taken per page, from a few offered.
 */
public enum Echo {
    /** Forging minigame windows a little wider. */
    STEADY_HAND(Family.CRAFT),
    /** Alchemy doses a little less toxic. */
    ALEMBIC_BLOOD(Family.CRAFT),
    /** An alloy's hidden property shown before you forge it. */
    SMITHS_EYE(Family.CRAFT),
    /** The research fund holds and refills more. */
    DEEP_INKWELL(Family.LORE),
    /** First finds pay more XP and Renown. */
    SECOND_SIGHT(Family.LORE),
    /** One more title worn, its boon at half strength. */
    MANY_NAMES(Family.LORE),
    /** Relics fed at the altar count for more. */
    HUNGRY_CORE(Family.RELIC),
    /** Falls hurt less; footsteps quieter. */
    LIGHT_STEP(Family.BODY),
    /** Backrooms exits and slipstreams last longer. */
    WAYWORN(Family.WORLD),
    /** More breath and pressure in the Abyss. */
    PRESSURE_BORN(Family.WORLD),
    /** Allies below your peak level nearby earn more Assimilation XP. */
    MENTOR(Family.KIN),
    /** Allies nearby take less from mobs scaled above them. */
    WARDENS_OATH(Family.KIN),
    /** Crewmates respawn with a short regeneration. */
    HEARTHKEEPER(Family.KIN);

    /** What a run leans toward: a run spent this way is offered more Echoes of the family. */
    public enum Family { CRAFT, LORE, RELIC, BODY, WORLD, KIN }

    public final Family family;

    Echo(Family family) {
        this.family = family;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The Echo with this id, or null. */
    public static Echo byId(String id) {
        if (id == null) return null;
        for (Echo e : values()) if (e.id().equals(id)) return e;
        return null;
    }
}
