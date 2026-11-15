package com.jams.relicforge.core.living;

import java.util.List;

/**
 * A living block's moving parts (plan 01): the block id's path ({@code kiln_bellows}) and its parts, each drawn on top of
 * the block's static model, which has those parts taken out. {@code emit} is what the moving part throws off, or null.
 */
public record LivingSpec(String block, List<PartSpec> parts, Emit emit) {
    public LivingSpec {
        parts = List.copyOf(parts);
    }

    public LivingSpec(String block, List<PartSpec> parts) {
        this(block, parts, null);
    }

    /**
     * What a moving part throws into the world, in model pixels for the block facing north.
     *
     * @param kind   sparks off a wheel's rim or drips off a wheel's top
     * @param part   the part it follows (its index in {@code parts})
     * @param radius the wheel's radius in pixels, from its pivot
     */
    public record Emit(Kind kind, int part, double radius) {
        public enum Kind {
            /** Above half speed: two embers a tick off the front of the rim, along the way it turns. */
            RIM_SPARKS,
            /** While it turns: a droplet off the top paddle every 15 to 25 ticks. */
            DRIPS
        }
    }

    /** True if any part answers this station moment. */
    public boolean listensFor(com.jams.relicforge.core.visual.StationMove move) {
        for (PartSpec p : parts) if (p.listensFor(move)) return true;
        return false;
    }

    /** True if a part turns only while water touches the block. */
    public boolean wantsWater() {
        for (PartSpec p : parts) if (p.wet()) return true;
        return false;
    }

    /** Fresh motion states for one placed block, phased by its position. */
    public PartState[] states(long phaseSeed) {
        PartState[] out = new PartState[parts.size()];
        for (int i = 0; i < out.length; i++) out[i] = new PartState(parts.get(i), phaseSeed);
        return out;
    }
}
