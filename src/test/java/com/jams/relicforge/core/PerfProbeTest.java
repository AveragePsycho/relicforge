package com.jams.relicforge.core;

import com.jams.relicforge.core.perf.BenchReport;
import com.jams.relicforge.core.perf.BenchSchedule;
import com.jams.relicforge.core.perf.PerfProbe;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The horde benchmark's probe (W0): rows, accumulation, percentiles, the off path, the ring, schedule and report. */
class PerfProbeTest {
    private static final int A = PerfProbe.section("test.a"), B = PerfProbe.section("test.b"), N = PerfProbe.counter("test.n");

    @Test
    void sectionsAreRegisteredOnceAndShared() {
        assertEquals(A, PerfProbe.section("test.a"));
        assertNotEquals(A, B);
        assertEquals("test.a", PerfProbe.name(A));
        assertTrue(PerfProbe.isCounter(N));
        assertFalse(PerfProbe.isCounter(A));
        assertEquals(A, PerfProbe.find("test.a"));
        assertEquals(-1, PerfProbe.find("test.none"));
    }

    @Test
    void addsAccumulateIntoTheRowInProgress() {
        PerfProbe p = PerfProbe.create("t");
        p.enable(true, 16);
        p.add(A, 100);
        p.add(A, 50);
        p.add(N, 3);
        p.frame();
        p.add(A, 7);
        p.frame();
        assertArrayEquals(new long[]{150, 7}, p.samples(A));
        assertArrayEquals(new long[]{0, 0}, p.samples(B));
        assertArrayEquals(new long[]{3, 0}, p.samples(N));
        assertEquals(2, p.frames());
    }

    @Test
    void nestedAndRepeatedBeginEndAddUpWithinOneRow() throws InterruptedException {
        PerfProbe p = PerfProbe.create("t");
        p.enable(true, 4);
        p.begin(A);
        p.begin(A); // nested: the outer pair is the one timed
        Thread.sleep(2);
        p.end(A);
        Thread.sleep(2);
        p.end(A);
        p.begin(A); // repeated: added on
        Thread.sleep(2);
        p.end(A);
        p.end(A); // an extra end does nothing
        p.frame();
        long v = p.samples(A)[0];
        assertTrue(v >= 6_000_000L, "expected at least 6 ms, got " + v);
        assertTrue(v < 2_000_000_000L);
    }

    @Test
    void percentilesOnAKnownSeries() {
        long[] ms = new long[100];
        for (int i = 0; i < 100; i++) ms[i] = (i + 1) * 1_000_000L; // 1..100 ms, shuffled order shouldn't matter
        for (int i = 0; i < 100; i += 2) { long x = ms[i]; ms[i] = ms[99 - i]; ms[99 - i] = x; }
        PerfProbe.Stats s = PerfProbe.Stats.of(ms, false);
        assertEquals(100, s.count());
        assertEquals(50.5, s.mean(), 1e-9);
        assertEquals(50, s.p50(), 1e-9);
        assertEquals(95, s.p95(), 1e-9);
        assertEquals(99, s.p99(), 1e-9);
        assertEquals(100, s.p999(), 1e-9);
        assertEquals(100, s.max(), 1e-9);
        // Rows over 8.33 / 11.1 / 16.7 / 33.3 / 50 ms.
        assertArrayEquals(new int[]{92, 89, 84, 67, 50}, s.over());
        PerfProbe.Stats c = PerfProbe.Stats.of(new long[]{4, 0, 2}, true);
        assertEquals(2, c.mean(), 1e-9);
        assertEquals(4, c.max(), 1e-9);
        assertTrue(c.counter());
        assertEquals(0, PerfProbe.Stats.of(new long[0], false).count());
    }

    @Test
    void disabledRecordsNothing() {
        PerfProbe p = PerfProbe.create("t");
        p.begin(A);
        p.end(A);
        p.add(A, 5);
        p.frame();
        assertFalse(p.enabled());
        assertEquals(0, p.frames());
        assertEquals(0, p.samples(A).length);
        p.enable(true, 4);
        p.add(A, 1);
        p.frame();
        p.enable(false, 4);
        p.add(A, 9);
        p.frame();
        assertArrayEquals(new long[]{1}, p.samples(A), "rows kept, nothing added while off");
        // The off path is a single boolean check: ten million calls stay far under a second.
        long t0 = System.nanoTime();
        for (int i = 0; i < 10_000_000; i++) { p.begin(A); p.end(A); }
        assertTrue(System.nanoTime() - t0 < 1_000_000_000L);
    }

    @Test
    void theRingKeepsTheNewestRowsInOrder() {
        PerfProbe p = PerfProbe.create("t");
        p.enable(true, 4);
        for (int i = 1; i <= 10; i++) { p.add(A, i); p.frame(); }
        assertEquals(10, p.frames());
        assertEquals(4, p.held());
        assertArrayEquals(new long[]{7, 8, 9, 10}, p.samples(A));
        p.reset();
        assertEquals(0, p.samples(A).length);
        p.add(A, 3);
        p.frame();
        assertArrayEquals(new long[]{3}, p.samples(A));
    }

    @Test
    void scheduleSettlesThenRecordsEachStation() {
        BenchSchedule s = new BenchSchedule(3, 2, 4); // stations of 6 ticks: 2 settle + 4 recorded
        assertEquals(18, s.totalTicks());
        assertTrue(s.stationStart(0));
        assertFalse(s.recording(1));
        assertTrue(s.recordStart(2));
        assertTrue(s.recording(5));
        assertTrue(s.recordEnd(6));
        assertTrue(s.stationStart(6));
        assertEquals(1, s.station(6));
        assertEquals(2, s.station(17));
        assertEquals(-1, s.station(18));
        assertTrue(s.recordEnd(18));
        assertFalse(s.recordEnd(0));
        assertEquals(0, s.spin(6), 1e-6);
        assertEquals(180, s.spin(9), 1e-6);
        int recorded = 0;
        for (int t = 0; t < s.totalTicks(); t++) if (s.recording(t)) recorded++;
        assertEquals(12, recorded);
    }

    @Test
    void reportWritesJsonTextAndTheSummaryLine() {
        BenchReport r = new BenchReport();
        r.meta.put("count", "600");
        r.meta.put("note", "a \"quoted\"\nline");
        BenchReport.Station s1 = new BenchReport.Station("S1", "overview");
        s1.server.sections.put("server.tick", PerfProbe.Stats.of(new long[]{2_000_000, 4_000_000, 60_000_000}, false));
        s1.server.facts.put("ticks", 3.0);
        r.stations.add(s1);
        r.overall.server.sections.putAll(s1.server.sections);
        r.overall.client = new BenchReport.Side();
        r.overall.client.sections.put("frame", PerfProbe.Stats.of(new long[]{8_000_000, 9_000_000, 20_000_000}, false));
        r.overall.client.sections.put("count.crowd", PerfProbe.Stats.of(new long[]{10, 20}, true));
        String json = r.json();
        assertTrue(json.contains("\"note\": \"a \\\"quoted\\\"\\nline\""), json);
        assertTrue(json.contains("\"server.tick\": {\"count\": 3"), json);
        assertTrue(json.contains("\"client\": null"), json); // S1 had no client results
        assertTrue(json.contains("\"over\": [1, 1, 1, 1, 1]"), json);
        assertEquals(count(json, '{'), count(json, '}'));
        assertEquals(count(json, '['), count(json, ']'));
        String text = r.text();
        assertTrue(text.contains("server.tick"));
        assertTrue(text.contains("client: no results"));
        assertEquals("Bench: frame p50 9.00 / p99 20.00 / max 20.00 ms, tick p50 4.00 / p99 60.00 ms. Saved x.json.", r.summary("x.json"));
        r.overall.client = null;
        assertTrue(r.summary("y").startsWith("Bench: frame n/a, tick p50"));
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }
}
