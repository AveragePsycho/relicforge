package com.jams.relicforge.core.living;

import com.jams.relicforge.core.visual.StationMove;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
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
 * @param period   RUN SWING or SLIDE only: ticks a rock takes, there and back (a treadle); 0 holds the part at full
 *                 while it runs (a hoist's hook, lowered while the work is dipped)
 * @param gain     IMPULSE: how hard a moment kicks it, by moment (a perfect strike 1.5); a moment not named gives 1
 * @param stops    RUN only: moments that end the run at once (the hoist rises when the work is finished)
 * @param randomSide IMPULSE only: each beat swings it one way or the other at random (a balance beam tipping)
 */
public record PartSpec(String model, double px, double py, double pz, Axis axis, Motion motion, Kind kind,
                       Set<StationMove> listens, double amount, int attack, int settle, double overshoot, boolean wet,
                       int period, Map<StationMove, Double> gain, Set<StationMove> stops, boolean randomSide) {

    public enum Axis { X, Y, Z }

    public enum Motion {
        /** Keeps turning: the value is an angle in degrees that grows by the current speed each tick. */
        TURN,
        /** Rocks about the pivot by the value in degrees. */
        SWING,
        /** Moves along the axis by the value in pixels. */
        SLIDE,
        /** Shrinks along the axis about the pivot: drawn at a scale of 1 minus the value (a bellows bag only). */
        SQUASH,
        /** IMPULSE only: each beat moves it on one step of {@code amount} degrees with a sprung stop (a ratchet). */
        STEP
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
        gain = gain.isEmpty() ? new EnumMap<>(StationMove.class) : new EnumMap<>(gain);
        stops = stops.isEmpty() ? EnumSet.noneOf(StationMove.class) : EnumSet.copyOf(stops);
        if (period < 0) throw new IllegalArgumentException("period must not be negative: " + model);
        if (attack < 1) throw new IllegalArgumentException("attack must be at least a tick: " + model);
        if (settle < 1) throw new IllegalArgumentException("settle must be at least a tick: " + model);
    }

    /** A beat: an IMPULSE part's swing or slide (motion SWING, SLIDE or SQUASH). */
    public static PartSpec impulse(String model, double px, double py, double pz, Axis axis, Motion motion, double amount,
                                   int attack, int settle, double overshoot, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, motion, Kind.IMPULSE, Set.of(on), amount, attack, settle, overshoot, false,
                0, Map.of(), Set.of(), false);
    }

    /** A ratchet: each beat turns it on one step of {@code step} degrees, stopping on a spring that settles in {@code settle}. */
    public static PartSpec step(String model, double px, double py, double pz, Axis axis, double step, int settle,
                                double overshoot, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, Motion.STEP, Kind.IMPULSE, Set.of(on), step, 1, settle, overshoot, false,
                0, Map.of(), Set.of(), false);
    }

    /**
     * Sustained work that rocks (SWING, degrees either side) or slides there and back (SLIDE, pixels either side) once
     * every {@code period} ticks while it runs, easing in over {@code spinUp} and back to rest over {@code spinDown}.
     */
    public static PartSpec rock(String model, double px, double py, double pz, Axis axis, Motion motion, double amount,
                                int period, int spinUp, int spinDown, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, motion, Kind.RUN, Set.of(on), amount, spinUp, spinDown, 0, false,
                period, Map.of(), Set.of(), false);
    }

    /** Sustained work that holds a part out (SLIDE pixels or SWING degrees) while it runs: eased out over {@code out}, back over {@code back}. */
    public static PartSpec hold(String model, double px, double py, double pz, Axis axis, Motion motion, double amount,
                                int out, int back, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, motion, Kind.RUN, Set.of(on), amount, out, back, 0, false,
                0, Map.of(), Set.of(), false);
    }

    /** Sustained turning: a wheel run by play. */
    public static PartSpec run(String model, double px, double py, double pz, Axis axis, double speed, int spinUp,
                               int spinDown, StationMove... on) {
        return new PartSpec(model, px, py, pz, axis, Motion.TURN, Kind.RUN, Set.of(on), speed, spinUp, spinDown, 0, false,
                0, Map.of(), Set.of(), false);
    }

    /** Idle turning, all day (wet: only while water touches the block). */
    public static PartSpec idle(String model, double px, double py, double pz, Axis axis, double speed, int spinUp,
                                int spinDown, boolean wet) {
        return new PartSpec(model, px, py, pz, axis, Motion.TURN, Kind.IDLE, Set.of(), speed, spinUp, spinDown, 0, wet,
                0, Map.of(), Set.of(), false);
    }

    /** The same part, kicked {@code g} times as hard by {@code move}. */
    public PartSpec gain(StationMove move, double g) {
        Map<StationMove, Double> m = new EnumMap<>(StationMove.class);
        m.putAll(gain);
        m.put(move, g);
        return new PartSpec(model, px, py, pz, axis, motion, kind, listens, amount, attack, settle, overshoot, wet, period, m, stops, randomSide);
    }

    /** The same part, its run ended at once by these moments. */
    public PartSpec stopsOn(StationMove... moves) {
        Set<StationMove> s = EnumSet.noneOf(StationMove.class);
        s.addAll(stops);
        s.addAll(Set.of(moves));
        return new PartSpec(model, px, py, pz, axis, motion, kind, listens, amount, attack, settle, overshoot, wet, period, gain, s, randomSide);
    }

    /** The same part, swinging to a random side each beat. */
    public PartSpec anySide() {
        return new PartSpec(model, px, py, pz, axis, motion, kind, listens, amount, attack, settle, overshoot, wet, period, gain, stops, true);
    }

    /** The same part under another model name (a tier's own copy of it). */
    public PartSpec model(String name) {
        return new PartSpec(name, px, py, pz, axis, motion, kind, listens, amount, attack, settle, overshoot, wet, period, gain, stops, randomSide);
    }

    public boolean listensFor(StationMove move) {
        return listens.contains(move) || stops.contains(move);
    }

    /** How hard {@code move} kicks it (1 unless the part names it). */
    public double gainOf(StationMove move) {
        return gain.getOrDefault(move, 1.0);
    }
}
