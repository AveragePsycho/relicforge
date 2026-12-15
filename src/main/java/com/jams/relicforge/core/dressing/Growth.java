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
    NEST(Mount.FLOOR, true),

    // ---- v3 (Jams V2/V3 A, 2026-12-15): big pieces for halls, small fill, traps -------------------------------------
    /** A mushroom three blocks tall, its cap overhanging a block each side; halls only. {@code data} = turn 0..3. */
    TOWERING_CAP(Mount.FLOOR, false),
    /** A fibrous column floor to ceiling, any height 2..8; halls only. {@code data} = its height in blocks. */
    STIPE_PILLAR(Mount.FLOOR, false),
    /** Two to three mushrooms, two blocks tall; halls, and big rooms' floors. {@code data} = turn 0..3. */
    CAP_STAND(Mount.FLOOR, false),
    /** Glowing caps hung from a hall's ceiling (light 6). {@code data} = turn 0..3. */
    LANTERNS(Mount.CEILING, false),
    /** A lace of threads two blocks long from the ceiling of a doorway or corridor; the second block hangs below. */
    VEIL(Mount.CEILING, false),
    /** A low lump of mould on any floor. {@code data} = turn 0..3. */
    MOUND(Mount.FLOOR, false),
    /** Trap: a shin-high strand across a doorway that shrieks when touched. {@code data} = axis it runs along (0 x, 1 z). */
    TRIPSTRAND(Mount.FLOOR, false),
    /** Trap: a hidden bump that bursts into a big spore cloud underfoot. */
    SPORE_MINE(Mount.FLOOR, false),
    /** Trap: root loops that hold whoever walks on them. */
    SNARE_MAT(Mount.FLOOR, false),
    /** Trap: a fleshy trumpet that swells and cries when someone comes near without sneaking. */
    CRIER_CAP(Mount.FLOOR, false);

    public enum Mount { ANY, FLOOR, WALL, CEILING }

    public final Mount mount;
    /** A big piece (sac, stalk, nest): at most one to a colony, so colonies are mostly small growth. */
    public final boolean hero;

    /** One of the traps. */
    public boolean trap() {
        return this == TRIPSTRAND || this == SPORE_MINE || this == SNARE_MAT || this == CRIER_CAP;
    }

    /** Placed only by the hall pass (open rooms), never as a colony or a single. */
    public boolean hall() {
        return this == TOWERING_CAP || this == STIPE_PILLAR || this == LANTERNS || trap();
    }

    Growth(Mount mount, boolean hero) {
        this.mount = mount;
        this.hero = hero;
    }
}
