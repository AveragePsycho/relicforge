package com.jams.relicforge.core.blight.hegemon;

/**
 * One part of a Hegemon's body (part 3, section 2 of project files blight/blight-hegemons-design.md), at rest, in the
 * body's frame (blocks from the ground under its middle; y up). Parts hang from their {@code parent} (-1: the root
 * core); a parent always comes before its children.
 *
 * @param at    where it hangs from its parent (the pivot it turns on)
 * @param dir   its direction (unit): along a spar, filament or loom; a plate's face; a core's, crown's or cage's axis;
 *              the axis a bud orbits on
 * @param size  a spar's, filament's or loom's length; else its radius
 * @param copy  which symmetry copy it belongs to (0 for the parts on the axis)
 * @param depth how deep in the grammar it grew (0: the axiom)
 * @param flags {@link #LEG}, {@link #FOOT}, {@link #CHAIN}, {@link #BUDDED}
 */
public record HegemonPart(Kind kind, int parent, V3 at, V3 dir, double size, int copy, int depth, int flags) {
    public enum Kind { CORE, SPAR, NODE, PLATE, FILAMENT, CROWN, BUD, CAGE, LOOM }

    /** A Strider's thigh (hip to knee) and shin (knee to the ground), posed by two-bone IK. */
    public static final int LEG = 1, FOOT = 2;
    /** A Coil's spine segment (it slithers). */
    public static final int CHAIN = 4;
    /** Part of a bud's small copy (no hitbox of its own: the bud is one). */
    public static final int BUDDED = 8;
    /** It orbits its parent round the body's up (an Orrery's shells). */
    public static final int ORBIT = 16;
    /** A Roller's rim plate (it folds up over the hub to expose it). */
    public static final int RIM = 32;

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    /** Its far end: along its direction for the long parts, else where it hangs. */
    public V3 end() {
        return switch (kind) {
            case SPAR, FILAMENT, LOOM -> at.add(dir.mul(size));
            default -> at;
        };
    }

    /** How thick it is (blocks from its axis): long parts thicken with their length, others are their size. */
    public double radius() {
        return switch (kind) {
            case SPAR -> 0.45 + size * 0.09;
            case FILAMENT -> 0.35 + size * 0.045;
            case LOOM -> 1.2 + size * 0.05;
            case NODE -> 0.55 + size * 0.5;
            default -> size;
        };
    }

    /**
     * Hitboxes it needs: a box per 6 blocks of spar and 5 of filament, one for a core, plate, bud, cage or loom, and one
     * for each half of a Strider's leg (at its knee and its ankle, where you cut it).
     */
    public int hitboxes() {
        if (has(BUDDED)) return 0;
        if (has(LEG) || has(FOOT)) return 1;
        return switch (kind) {
            case CORE, PLATE, BUD, CAGE, LOOM -> 1;
            case SPAR -> (int) Math.ceil(size / 6);
            case FILAMENT -> (int) Math.ceil(size / 5);
            case NODE, CROWN -> 0;
        };
    }

    HegemonPart withParent(int p) {
        return new HegemonPart(kind, p, at, dir, size, copy, depth, flags);
    }
}
