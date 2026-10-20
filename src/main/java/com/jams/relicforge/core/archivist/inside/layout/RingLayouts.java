package com.jams.relicforge.core.archivist.inside.layout;

/**
 * The seeded layouts of all three rings (blight/archivist-inside-design.md G1A-G4A): ring one {@link RingOneLayout},
 * ring two {@link StacksLayout}, ring three {@link ScriptoriumLayout}. The world's seed is set once the server is
 * about to start (and sent to clients, which draw from the same layouts); {@link #current} gives this world's districts,
 * built once each and kept. Built off the server thread too (the generator), so the cache only ever holds pure results.
 */
public final class RingLayouts {
    private RingLayouts() {}

    public static final int DISTRICTS = 6;

    private static volatile long seed;
    private static volatile boolean seeded;
    private static volatile DistrictLayout[][] cache = new DistrictLayout[4][DISTRICTS];

    /** This world's seed: the layouts are rolled from it. */
    public static void seed(long worldSeed) {
        if (seeded && worldSeed == seed) return;
        seed = worldSeed;
        cache = new DistrictLayout[4][DISTRICTS];
        seeded = true;
    }

    public static long seed() {
        return seed;
    }

    /** Whether the world's seed has been set (before it is, layouts roll from 0). */
    public static boolean seeded() {
        return seeded;
    }

    /** District d of ring 1, 2 or 3 in this world. */
    public static DistrictLayout current(int ring, int d) {
        DistrictLayout[][] c = cache;
        DistrictLayout l = c[ring][d];
        if (l == null) {
            l = of(seed, ring, d);
            c[ring][d] = l;
        }
        return l;
    }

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
