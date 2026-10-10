package com.jams.relicforge.core.blight.works;

/**
 * What one block of a Work is (part 4, the Works, step 2). The game turns each into a block of the Works' set; the
 * first three are not blocks but what to do with the ground.
 */
public enum Part {
    /** Clear natural ground to air (a terrace cut into a hill, a trench). Never touches anything built. */
    CUT(false),
    /** Open air inside a Work: clears natural ground and the Work's own blocks left over from an older shape. */
    AIR(false),
    /** Chitin, only where there is nothing solid already (a terrace filled out over a dip). */
    FILL(false),
    CHITIN(true),
    PLATE(true),
    PILLAR(true),
    PILLAR_X(true),
    PILLAR_Z(true),
    GLYPH(true),
    GRILLE(true),
    TRUSS(true),
    COMB(true),
    PIPE(true),
    MEMBRANE(true),
    LENS(true),
    ROTOR(true),
    STRUT(true),
    STRUT_X(true),
    STRUT_Z(true),
    GANTRY(true),
    GANTRY_TOP(true),
    /** A lens hung under a beam, turned over (rf212). */
    LENS_DOWN(true),
    /** The defences (rf214, step 4): a Ward pylon's core, a lens turret, a gallery mortar, a sentry port, a thorn cell
     *  (lit comb that spikes), a tether post on a conduit. */
    WARD(true),
    TURRET(true),
    MORTAR(true),
    PORT(true),
    THORN(true),
    TETHER(true),
    /** A specimen case's lower block (rf217): what the Index keeps, turning inside it. */
    SPECIMEN(true),
    /** Plating with one of what it ate fused into its face, breathing on the beat (rf219). */
    BODY(true),
    /** A vent through a wall at floor height (rf222): Tenders pass through it, nothing else does. */
    VENT(true);

    /** Whether it is a built block (raised as a scaffold of truss first, then made what it is). */
    public final boolean built;

    Part(boolean built) {
        this.built = built;
    }

    /** Whether the builder raises it through a truss scaffold first (built, and not the scaffold itself or plain chitin). */
    public boolean scaffolded() {
        return built && this != TRUSS && this != CHITIN;
    }
}
