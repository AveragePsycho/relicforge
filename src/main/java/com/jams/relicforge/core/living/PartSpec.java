package com.jams.relicforge.core.living;

import com.jams.relicforge.core.visual.StationMove;

import java.util.EnumSet;
import java.util.Set;

/**
 * One moving part of a living block (plan 01, living blocks): the extra model drawn by the block entity renderer, where
 * it pivots or slides, and how it moves. Coordinates are model pixels for the block facing north (0-16), as in the
 * generator that writes the model; the renderer turns them with the block's facing.
 *
 * @param model    the part's model, {@code block/<model>} (written by the block's generator)
 * @param px       pivot, x in pixels
 * @param py       pivot, y
 * @param pz       pivot, z
 * @param axis     the axis it turns about, slides along or squashes on
 * @param motion   what the value does to the part
 * @param kind     what drives the value
 * @param listens  the station moments that drive it (IMPULSE kicks, RUN keeps running); empty for IDLE
 * @param amount   TURN: top speed in degrees a tick (signed); SWING: degrees at full; SLIDE: pixels at full;
 *                 SQUASH: the share of its height lost at full (0.45 leaves it at 0.55)
 * @param attack   IMPULSE: ticks to full; RUN and IDLE: ticks to spin up
 * @param settle   IMPULSE: ticks back to rest; RUN and IDLE: ticks to spin down
 * @param overshoot IMPULSE only: how far past rest it swings once, as a share of full
 * @param wet      IDLE only: turns only while water touches the block (a water wheel)
 */
public record PartSpec(String model, double px, double py, double pz, Axis axis, Motion motion, Kind kind,
                       Set<StationMove> listens, double amount, int attack, int settle, double overshoot, boolean wet) {

    public enum Axis { X, Y, Z }

    public enum Motion {
        /** Keeps turning: the value is an angle in degrees that grows by the current speed each tick. */
        TURN,
        /** Rocks about the pivot by the value in degrees. */
        SWING,
        /** Moves along the axis by the value in pixels. */
        SLIDE,
        /** Shrinks along the axis about the pivot: drawn at a scale of 1 minus the value (a bellows bag only). */
        SQUASH
    }

    public enum Kind {
        /** Slow and constant, driven by time and a per-position phase (a water wheel). */
        IDLE,
        /** A beat from play: fast attack, slow settle with one small overshoot. */
        IMPULSE,
        /** Sustained work: spins up, holds while beats keep coming, spins down. */
        RUN
    }

    public PartSpec {
        listens = listens.isEmpty() ? EnumSet.noneOf(StationMove.class) : EnumSet.copyOf(listens);
        if (attack < 1) throw new IllegalArgumentException("attack must be at least a tick: " + model);
        if (settle < 1) throw new IllegalArgumentException("settle must be at least a tick: " + model);
    }

    /** A beat: an IMPULSE part's swing or slide (motion SWING, SLIDE or SQUASH). */
    public static PartSpec impulse(String model, double px, double py, double pz, Axis axis, Motion motion, double amount,
                                   int attack, int settle, double overshoot, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, motion, Kind.IMPULSE, Set.of(on), amount, attack, settle, overshoot, false);
    }

    /** Sustained turning: a wheel run by play. */
    public static PartSpec run(String model, double px, double py, double pz, Axis axis, double speed, int spinUp,
                               int spinDown, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, Motion.TURN, Kind.RUN, Set.of(on), speed, spinUp, spinDown, 0, false);
    }

    /** Idle turning, all day (wet: only while water touches the block). */
    public static PartSpec idle(String model, double px, double py, double pz, Axis axis, double speed, int spinUp,
                                int spinDown, boolean wet) {
        return new PartSpec(model, px, py, pz, axis, Motion.TURN, Kind.IDLE, Set.of(), speed, spinUp, spinDown, 0, wet);
    }

    public boolean listensFor(StationMove move) {
        return listens.contains(move);
    }
}
