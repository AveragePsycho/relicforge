package com.jams.relicforge.core.perf;

import java.util.Arrays;

/**
 * Section timer for the horde benchmark (horde rework W0). One instance per thread that records: {@link #CLIENT} (render
 * thread, a row per frame), {@link #CLIENT_TICK} (client thread, a row per client tick) and {@link #SERVER} (server
 * thread, a row per server tick). Section names are shared by every instance and registered once, from static init:
 * <pre>
 *   static final int NAV = PerfProbe.section("horde.nav");
 *   PerfProbe.SERVER.begin(NAV); ... PerfProbe.SERVER.end(NAV);
 * </pre>
 * Nested and repeated begin/end of one section within a row add up into that row; {@link #add} folds in time code
 * already measured; {@link #frame} closes the row. Rows go into ring buffers made by {@link #enable}, so nothing is
 * allocated while recording. When off, begin/end/add/frame are one plain boolean check. Not thread safe: an instance
 * belongs to one thread (registration is the only shared, locked step).
 * <p>A <i>counter</i> section ({@link #counter}) holds counts per row (bodies drawn, figures drawn) instead of nanoseconds.
 */
public final class PerfProbe {
    /** Most sections there can be (all instances share the ids). */
    public static final int MAX_SECTIONS = 128;

    public static final PerfProbe CLIENT = new PerfProbe("client");
    public static final PerfProbe CLIENT_TICK = new PerfProbe("client_tick");
    public static final PerfProbe SERVER = new PerfProbe("server");

    private static final String[] NAMES = new String[MAX_SECTIONS];
    private static final boolean[] COUNTER = new boolean[MAX_SECTIONS];
    private static int registered;

    /** Registers (or finds) a timed section; the id is the same in every instance. */
    public static int section(String name) {
        return register(name, false);
    }

    /** Registers (or finds) a counter section: {@link #add} adds counts, stats are per-row counts, not ms. */
    public static int counter(String name) {
        return register(name, true);
    }

    private static synchronized int register(String name, boolean counter) {
        for (int i = 0; i < registered; i++) if (NAMES[i].equals(name)) return i;
        if (registered == MAX_SECTIONS) throw new IllegalStateException("too many perf sections: " + name);
        NAMES[registered] = name;
        COUNTER[registered] = counter;
        return registered++;
    }

    public static synchronized int sections() {
        return registered;
    }

    public static String name(int id) {
        return NAMES[id];
    }

    public static boolean isCounter(int id) {
        return COUNTER[id];
    }

    /** The id of a registered section, or -1. */
    public static synchronized int find(String name) {
        for (int i = 0; i < registered; i++) if (NAMES[i].equals(name)) return i;
        return -1;
    }

    // ------------------------------------------------------------------ one instance

    public final String label;
    /** Plain (not volatile) on purpose: read on every begin/end by the owning thread only. */
    private boolean on;
    private final long[] cur = new long[MAX_SECTIONS];
    private final long[] started = new long[MAX_SECTIONS];
    private final int[] depth = new int[MAX_SECTIONS];
    private long[][] rows = new long[MAX_SECTIONS][];
    private int capacity, pos;
    private long frames;

    PerfProbe(String label) {
        this.label = label;
    }

    /** A private instance (tests, offline tools). */
    public static PerfProbe create(String label) {
        return new PerfProbe(label);
    }

    public boolean enabled() {
        return on;
    }

    /**
     * Turns recording on (preallocating a ring of {@code capacity} rows for every section registered so far) or off.
     * Turning on also clears what was recorded. Sections registered after this call are not recorded until the next one.
     */
    public void enable(boolean enable, int capacity) {
        if (enable) {
            if (capacity < 1) throw new IllegalArgumentException("capacity " + capacity);
            int n = sections();
            if (capacity != this.capacity) rows = new long[MAX_SECTIONS][];
            for (int i = 0; i < n; i++) if (rows[i] == null) rows[i] = new long[capacity];
            this.capacity = capacity;
            reset();
        }
        on = enable;
    }

    /** Forgets every row and the row in progress (keeps the buffers and on/off). */
    public void reset() {
        Arrays.fill(cur, 0);
        Arrays.fill(depth, 0);
        pos = 0;
        frames = 0;
    }

    public void begin(int id) {
        if (!on) return;
        if (depth[id]++ == 0) started[id] = System.nanoTime();
    }

    public void end(int id) {
        if (!on) return;
        if (depth[id] > 0 && --depth[id] == 0) cur[id] += System.nanoTime() - started[id];
    }

    /** Adds nanoseconds (or counts, for a counter) to the row in progress. */
    public void add(int id, long value) {
        if (!on) return;
        cur[id] += value;
    }

    /** Closes the row in progress. A section still open carries its time into the next row. */
    public void frame() {
        if (!on) return;
        long[][] r = rows;
        int p = pos;
        for (int i = 0; i < MAX_SECTIONS; i++) {
            long[] row = r[i];
            if (row == null) break; // rows are made in id order
            row[p] = cur[i];
            cur[i] = 0;
        }
        pos = p + 1 == capacity ? 0 : p + 1;
        frames++;
    }

    /** Rows closed since the last enable/reset (may be more than the ring holds). */
    public long frames() {
        return frames;
    }

    /** Rows the ring holds now. */
    public int held() {
        return (int) Math.min(frames, capacity);
    }

    /** The held rows of one section, oldest first (a copy; empty when the section was never recorded). */
    public long[] samples(int id) {
        if (id < 0 || id >= MAX_SECTIONS || rows[id] == null) return new long[0];
        int n = held();
        long[] out = new long[n];
        int start = frames > capacity ? pos : 0;
        long[] row = rows[id];
        for (int i = 0; i < n; i++) out[i] = row[(start + i) % capacity];
        return out;
    }

    /** Statistics of one section over the held rows. */
    public Stats stats(int id) {
        return Stats.of(samples(id), isCounter(id));
    }

    /**
     * Statistics of a series of rows. For a timed section the values are in ms; for a counter they are counts.
     * {@code over[k]} counts rows above {@link #THRESHOLDS_MS}[k] (timed sections only).
     */
    public record Stats(int count, double mean, double p50, double p95, double p99, double p999, double max,
                        boolean counter, int[] over) {
        public static Stats of(long[] raw, boolean counter) {
            int n = raw.length;
            int[] over = new int[THRESHOLDS_MS.length];
            if (n == 0) return new Stats(0, 0, 0, 0, 0, 0, 0, counter, over);
            long[] s = raw.clone();
            Arrays.sort(s);
            double unit = counter ? 1 : 1e6, sum = 0;
            for (long v : s) sum += v;
            if (!counter)
                for (int k = 0; k < THRESHOLDS_MS.length; k++) {
                    long limit = (long) (THRESHOLDS_MS[k] * 1e6);
                    int c = 0;
                    for (int i = n - 1; i >= 0 && s[i] > limit; i--) c++;
                    over[k] = c;
                }
            return new Stats(n, sum / n / unit, rank(s, 0.50) / unit, rank(s, 0.95) / unit, rank(s, 0.99) / unit,
                    rank(s, 0.999) / unit, s[n - 1] / unit, counter, over);
        }

        /** Nearest-rank percentile of a sorted series. */
        static long rank(long[] sorted, double q) {
            int i = (int) Math.ceil(q * sorted.length) - 1;
            return sorted[Math.max(0, Math.min(sorted.length - 1, i))];
        }
    }

    /** Frame/tick limits the report counts rows over: 120 fps, 90 fps, 60 fps, 30 fps, one server tick. */
    public static final double[] THRESHOLDS_MS = {8.33, 11.1, 16.7, 33.3, 50};

    /** Joins series (the overall figures from per-station rows). */
    public static long[] concat(java.util.List<long[]> parts) {
        int n = 0;
        for (long[] p : parts) n += p.length;
        long[] out = new long[n];
        int at = 0;
        for (long[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }
}
