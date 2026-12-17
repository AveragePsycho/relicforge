package com.jams.relicforge.core.perf;

/**
 * The horde benchmark's clock (W0): {@code stations} stations one after another, each a settle (not recorded, so the
 * crowd and the chunk loads catch up after the teleport) then {@code recordTicks} recorded ticks. Tick 0 is the first
 * station's start; everything is a pure function of the tick, so a run is the same every time.
 */
public final class BenchSchedule {
    public final int stations, settleTicks, recordTicks;

    public BenchSchedule(int stations, int settleTicks, int recordTicks) {
        if (stations < 1 || settleTicks < 0 || recordTicks < 1) throw new IllegalArgumentException();
        this.stations = stations;
        this.settleTicks = settleTicks;
        this.recordTicks = recordTicks;
    }

    public int stationTicks() {
        return settleTicks + recordTicks;
    }

    public int totalTicks() {
        return stations * stationTicks();
    }

    /** The station tick {@code t} belongs to, or -1 once the run is over (or before it). */
    public int station(int t) {
        return t < 0 || t >= totalTicks() ? -1 : t / stationTicks();
    }

    /** Ticks since the station's start. */
    public int into(int t) {
        return t - station(t) * stationTicks();
    }

    /** The player is moved to the station's spot at this tick. */
    public boolean stationStart(int t) {
        return station(t) >= 0 && into(t) == 0;
    }

    /** Recording of the station begins at the start of this tick. */
    public boolean recordStart(int t) {
        return station(t) >= 0 && into(t) == settleTicks;
    }

    /** True for ticks whose cost goes into the station's statistics. */
    public boolean recording(int t) {
        return station(t) >= 0 && into(t) >= settleTicks;
    }

    /** Recording of the station that just ran ends at the start of this tick (the next station's start, or the end). */
    public boolean recordEnd(int t) {
        return t > 0 && t <= totalTicks() && t % stationTicks() == 0;
    }

    /** For a turning station: yaw offset in degrees, one whole turn over the station (settle included). */
    public float spin(int t) {
        return station(t) < 0 ? 0 : 360f * into(t) / stationTicks();
    }
}
