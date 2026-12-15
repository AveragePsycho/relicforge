package com.jams.relicforge.core.dressing;

/**
 * The Bloom's growth blocks in infected buildings (outbreak thread G, approved 2026-12-15). Where each sits, and what
 * it needs round it, is decided in {@link Dresser}; what each one does is the block's own business.
 */
public enum Growth {
    /** Mould layer on any face (a multiface block, like glow lichen). The commonest and the cheapest. */
    FILM(Mount.ANY, false),
    /** Shelf fungus on a wall, one tier per stage. */
    BRACKET(Mount.WALL, false),
    /** One to four caps on the floor. */
    CAPS(Mount.FLOOR, false),
    /** Strands hung from a ceiling (doorways; whole ceilings underground). Rustles when pushed through. */
    CURTAIN(Mount.CEILING, false),
    /** A spore sac, hung or on the floor. Bursts. */
    SAC(Mount.CEILING, true),
    /** Puffballs on the floor. Pop when stepped on. */
    PUFFBALL(Mount.FLOOR, false),
    /** A vent stalk on the floor, two blocks tall. Vents on a timer. */
    STALK(Mount.FLOOR, true),
    /** Gill tiers up a wall, faintly lit. */
    GILLS(Mount.WALL, false),
    /** A sleeper's day bed: two floor blocks long. */
    NEST(Mount.FLOOR, true);

    public enum Mount { ANY, FLOOR, WALL, CEILING }

    public final Mount mount;
    /** A big piece (sac, stalk, nest): at most one to a colony, so colonies are mostly small growth. */
    public final boolean hero;

    Growth(Mount mount, boolean hero) {
        this.mount = mount;
        this.hero = hero;
    }
}
