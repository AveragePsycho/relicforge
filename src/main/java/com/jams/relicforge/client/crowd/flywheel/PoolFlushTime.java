package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.core.perf.PerfProbe;

/**
 * Flywheel's mesh pool rewrites as the bench sees them (round 7b, from mixin/client/FlywheelPoolTimeMixin): the
 * section {@code horde.render.gpu.flush} is the time of each flush that rewrote the pool (whole frame row, any engine,
 * Create's meshes included), {@code count.crowd.gpu.flushkb} the kilobytes it wrote. A flush with nothing to do is not
 * counted. Render thread only.
 */
public final class PoolFlushTime {
    static final int FLUSH = PerfProbe.section("horde.render.gpu.flush");
    static final int COUNT_KB = PerfProbe.counter("count.crowd.gpu.flushkb");

    private static long t0, bytes;

    private PoolFlushTime() {}

    public static void start() {
        bytes = -1;
        t0 = PerfProbe.CLIENT.enabled() ? System.nanoTime() : 0;
    }

    public static void wrote(long n) {
        bytes = n;
    }

    public static void end() {
        if (t0 == 0 || bytes < 0) return;
        PerfProbe probe = PerfProbe.CLIENT;
        probe.add(FLUSH, System.nanoTime() - t0);
        probe.add(COUNT_KB, bytes >> 10);
        t0 = 0;
    }
}
