package com.jams.relicforge.core.archivist.inside.layout;

/**
 * The seeded layouts of all three rings (blight/archivist-inside-design.md G1A-G4A): ring one {@link RingOneLayout},
 * ring two {@link StacksLayout}, ring three {@link ScriptoriumLayout}. A prototype feeding previews and tests; the
 * generator and the server still read the fixed plans.
 */
public final class RingLayouts {
    private RingLayouts() {}

    public static final int DISTRICTS = 6;

    /** District d of ring 1, 2 or 3, rolled from the world's seed. */
    public static DistrictLayout of(long worldSeed, int ring, int d) {
        return switch (ring) {
            case 1 -> RingOneLayout.build(worldSeed, d);
            case 2 -> StacksLayout.build(worldSeed, d);
            case 3 -> ScriptoriumLayout.build(worldSeed, d);
            default -> throw new IllegalArgumentException("ring " + ring);
        };
    }
}
