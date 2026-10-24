package com.jams.relicforge.core.barrier;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Barrier Arts rite's numbers (core.rite.BarrierRite), read from its parameters.
 *
 * @param boxes         boxes of force it keeps up at once (the oldest gives way to a new one)
 * @param holdSeconds   how long a perfectly fitted box holds (a loose one less: BoxMath.holdShare)
 * @param slots         techniques its chain holds
 * @param nesting       whether a box can close inside another (Fabled up: the cage and nested boxes)
 * @param erase         whether a crushed box erases what it closes (Mythic)
 * @param structSeconds how long its force blocks stand (slab, pillar, wall, stair)
 * @param crushShare    what a crush deals each second, as a share of the relic's hit
 * @param trueEdge      every box fits as closely as a box can (the true_edge modifier)
 * @param practiceMult  practice each cast earns, multiplied
 */
public record BarrierSpec(int boxes, double holdSeconds, int slots, boolean nesting, boolean erase, int structSeconds, double crushShare,
                          boolean trueEdge, double practiceMult) {

    public static BarrierSpec of(Rite rite) {
        return new BarrierSpec(Math.max(1, rite.integer("boxes", 1)), Math.max(1, rite.num("hold", 5)), Math.max(1, rite.integer("slots", 2)),
                rite.flag("nesting"), rite.flag("erase"), Math.max(4, rite.integer("structure", 12)), Math.max(0, rite.num("crush", 0.5)),
                rite.flag("true_edge"), Math.max(0.5, rite.num("practice", 1)));
    }

    /** Ticks a box of {@code fit} holds. */
    public int holdTicks(double fit) {
        return (int) Math.round(holdSeconds * 20 * BoxMath.holdShare(trueEdge ? 1 : fit));
    }
}
