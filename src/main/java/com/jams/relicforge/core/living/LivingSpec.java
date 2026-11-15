package com.jams.relicforge.core.living;

import java.util.ArrayList;
import java.util.List;

/**
 * A living block's moving parts (plan 01): the block id's path ({@code kiln_bellows}) and its parts, each drawn on top of
 * the block's static model, which has those parts taken out. {@code emit} is what the block throws off, or null.
 * {@code tiered}: a workshop station with crude, tempered and resonant looks, each with its own copy of every part
 * ({@code lathe__spindle}, {@code lathe_tempered__spindle}, {@code lathe_resonant__spindle}), as the tiers recolour them.
 */
public record LivingSpec(String block, List<PartSpec> parts, Emit emit, boolean tiered) {
    /** The tiers' model suffixes, crude first (block.StationTier). */
    public static final List<String> TIERS = List.of("", "_tempered", "_resonant");

    public LivingSpec {
        parts = List.copyOf(parts);
    }

    public LivingSpec(String block, List<PartSpec> parts) {
        this(block, parts, null, false);
    }

    public LivingSpec(String block, List<PartSpec> parts, Emit emit) {
        this(block, parts, emit, false);
    }

    /** The same block, with a copy of each part per tier. */
    public LivingSpec tiers() {
        return new LivingSpec(block, parts, emit, true);
    }

    /**
     * What a block throws into the world, in model pixels for the block facing north.
     *
     * @param kind   sparks off a wheel's rim, drips off a wheel's top, shavings off a lathe's work, drips from a spout
     * @param part   the part it follows (its index in {@code parts}), or -1 for none (a spout that is part of the body)
     * @param radius the wheel's radius in pixels, from its pivot
     * @param x      SHAVINGS and SPOUT_DRIPS: where they start
     */
    public record Emit(Kind kind, int part, double radius, double x, double y, double z) {
        public Emit(Kind kind, int part, double radius) {
            this(kind, part, radius, 0, 0, 0);
        }

        /** Drops from a spout at (x, y, z) every 30 to 50 ticks, all day. */
        public static Emit spout(double x, double y, double z) {
            return new Emit(Kind.SPOUT_DRIPS, -1, 0, x, y, z);
        }

        /** Shavings off the work at (x, y, z) every 3 ticks while {@code part} turns at speed. */
        public static Emit shavings(int part, double x, double y, double z) {
            return new Emit(Kind.SHAVINGS, part, 0, x, y, z);
        }

        public enum Kind {
            /** Above half speed: two embers a tick off the front of the rim, along the way it turns. */
            RIM_SPARKS,
            /** While it turns: a droplet off the top paddle every 15 to 25 ticks. */
            DRIPS,
            /** Above half speed: a curl of wood off the work every 3 ticks, thrown towards the front. */
            SHAVINGS,
            /** All day: a droplet from the spout every 30 to 50 ticks (and one on each LAB_DRIP beat). */
            SPOUT_DRIPS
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

    /** A part's model for a tier ({@code ""}, {@code "_tempered"} or {@code "_resonant"}): {@code lathe_tempered__spindle}. */
    public String model(PartSpec part, String tier) {
        if (!tiered || tier.isEmpty()) return part.model();
        int cut = part.model().indexOf("__");
        return part.model().substring(0, cut) + tier + part.model().substring(cut);
    }

    /** Every part model this block draws, in every tier it has. */
    public List<String> models() {
        List<String> out = new ArrayList<>();
        for (String tier : tiered ? TIERS : List.of("")) for (PartSpec p : parts) out.add(model(p, tier));
        return out;
    }
}
