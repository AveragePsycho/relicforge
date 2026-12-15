package com.jams.relicforge.core.dressing;

/**
 * The Bloom's growth blocks in infected buildings (outbreak thread G, approved 2026-12-15). Where each sits, and what
 * it needs round it, is decided in {@link Dresser}; what each one does is the block's own business.
 */
public enum Growth {
    /** Mould layer on any face (a multiface block, like glow lichen). The commonest and the cheapest. */
    FILM(Mount.ANY),
    /** Shelf fungus on a wall, one tier per stage. */
    BRACKET(Mount.WALL),
    /** One to four caps on the floor. */
    CAPS(Mount.FLOOR),
    /** Strands hung from a ceiling (doorways; whole ceilings underground). Rustles when pushed through. */
    CURTAIN(Mount.CEILING),
    /** A spore sac, hung or on the floor. Bursts. */
    SAC(Mount.CEILING),
    /** Puffballs on the floor. Pop when stepped on. */
    PUFFBALL(Mount.FLOOR),
    /** A vent stalk on the floor, two blocks tall. Vents on a timer. */
    STALK(Mount.FLOOR),
    /** Gill tiers up a wall, faintly lit. */
    GILLS(Mount.WALL),
    /** A sleeper's day bed: two floor blocks long. */
    NEST(Mount.FLOOR);

    public enum Mount { ANY, FLOOR, WALL, CEILING }

    public final Mount mount;

    Growth(Mount mount) {
        this.mount = mount;
    }
}
