package com.jams.relicforge.core.perf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The horde benchmark's report (W0): per station and overall, the server's and the client's sections as
 * {@link PerfProbe.Stats}, plus facts (counts, GC, allocation, shader pack, render distance, window). Writes the JSON
 * file and the text table beside it; pure, so the report's shape is tested without a game.
 */
public final class BenchReport {
    /** One side (server or client) of one station: section stats in registration order, then plain facts. */
    public static final class Side {
        public final Map<String, PerfProbe.Stats> sections = new LinkedHashMap<>();
        public final Map<String, Double> facts = new LinkedHashMap<>();

        public boolean isEmpty() {
            return sections.isEmpty() && facts.isEmpty();
        }
    }

    public static final class Station {
        public final String id, name;
        public Side server = new Side(), client;

        public Station(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public final Map<String, String> meta = new LinkedHashMap<>();
    public final List<Station> stations = new ArrayList<>();
    public final Station overall = new Station("all", "Overall");

    public Station station(String id) {
        for (Station s : stations) if (s.id.equals(id)) return s;
        return null;
    }

    // ------------------------------------------------------------------ JSON

    public String json() {
        StringBuilder b = new StringBuilder(8192);
        b.append("{\n  \"meta\": {");
        int k = 0;
        for (var e : meta.entrySet()) {
            b.append(k++ == 0 ? "\n" : ",\n").append("    ").append(str(e.getKey())).append(": ").append(str(e.getValue()));
        }
        b.append("\n  },\n  \"thresholds_ms\": [");
        for (int i = 0; i < PerfProbe.THRESHOLDS_MS.length; i++) b.append(i == 0 ? "" : ", ").append(num(PerfProbe.THRESHOLDS_MS[i]));
        b.append("],\n  \"stations\": [");
        for (int i = 0; i < stations.size(); i++) {
            b.append(i == 0 ? "\n" : ",\n");
            station(b, stations.get(i));
        }
        b.append("\n  ],\n  \"overall\": ");
        station(b, overall);
        b.append("\n}\n");
        return b.toString();
    }

    private static void station(StringBuilder b, Station s) {
        b.append("    {\"id\": ").append(str(s.id)).append(", \"name\": ").append(str(s.name));
        b.append(",\n     \"server\": ");
        side(b, s.server);
        b.append(",\n     \"client\": ");
        if (s.client == null) b.append("null");
        else side(b, s.client);
        b.append("}");
    }

    private static void side(StringBuilder b, Side side) {
        b.append("{\"sections\": {");
        int k = 0;
        for (var e : side.sections.entrySet()) {
            PerfProbe.Stats st = e.getValue();
            b.append(k++ == 0 ? "\n" : ",\n").append("       ").append(str(e.getKey())).append(": {\"count\": ").append(st.count())
                    .append(", \"unit\": ").append(str(st.counter() ? "count" : "ms"))
                    .append(", \"mean\": ").append(num(st.mean())).append(", \"p50\": ").append(num(st.p50()))
                    .append(", \"p95\": ").append(num(st.p95())).append(", \"p99\": ").append(num(st.p99()))
                    .append(", \"p999\": ").append(num(st.p999())).append(", \"max\": ").append(num(st.max()));
            if (!st.counter()) {
                b.append(", \"over\": [");
                for (int i = 0; i < st.over().length; i++) b.append(i == 0 ? "" : ", ").append(st.over()[i]);
                b.append("], \"over_pct\": [");
                for (int i = 0; i < st.over().length; i++) b.append(i == 0 ? "" : ", ").append(num(pct(st.over()[i], st.count())));
                b.append("]");
            }
            b.append("}");
        }
        b.append("},\n      \"facts\": {");
        k = 0;
        for (var e : side.facts.entrySet()) b.append(k++ == 0 ? "" : ", ").append(str(e.getKey())).append(": ").append(num(e.getValue()));
        b.append("}}");
    }

    static double pct(int n, int of) {
        return of == 0 ? 0 : 100.0 * n / of;
    }

    static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "null";
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return String.format(Locale.ROOT, "%.4f", v);
    }

    static String str(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    // ------------------------------------------------------------------ text

    public String text() {
        StringBuilder b = new StringBuilder(8192);
        b.append("Horde benchmark\n");
        for (var e : meta.entrySet()) b.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        List<Station> all = new ArrayList<>(stations);
        all.add(overall);
        for (Station s : all) {
            b.append('\n').append("== ").append(s.id).append(' ').append(s.name).append('\n');
            table(b, "server", s.server);
            if (s.client == null) b.append("  client: no results\n");
            else table(b, "client", s.client);
        }
        return b.toString();
    }

    private static void table(StringBuilder b, String label, Side side) {
        b.append(String.format(Locale.ROOT, "  %-22s %7s %8s %8s %8s %8s %8s %8s  %s%n", label, "rows", "mean", "p50", "p95",
                "p99", "p99.9", "max", ">8.33 >11.1 >16.7 >33.3 >50 ms (%)"));
        for (var e : side.sections.entrySet()) {
            PerfProbe.Stats st = e.getValue();
            b.append(String.format(Locale.ROOT, "  %-22s %7d %8.3f %8.3f %8.3f %8.3f %8.3f %8.3f  ", e.getKey(), st.count(), st.mean(),
                    st.p50(), st.p95(), st.p99(), st.p999(), st.max()));
            if (st.counter()) b.append("(count)");
            else
                for (int i = 0; i < st.over().length; i++)
                    b.append(String.format(Locale.ROOT, "%d (%.1f) ", st.over()[i], pct(st.over()[i], st.count())));
            b.append('\n');
        }
        if (!side.facts.isEmpty()) {
            b.append("  ");
            int k = 0;
            for (var e : side.facts.entrySet()) b.append(k++ == 0 ? "" : ", ").append(e.getKey()).append(' ').append(num(e.getValue()));
            b.append('\n');
        }
    }

    // ------------------------------------------------------------------ summary

    /** "Bench: frame p50 X / p99 Y / max Z ms, tick p50 X / p99 Y ms. Saved file." */
    public String summary(String file) {
        PerfProbe.Stats f = overall.client == null ? null : overall.client.sections.get("frame");
        PerfProbe.Stats t = overall.server.sections.get("server.tick");
        String frame = f == null || f.count() == 0 ? "frame n/a"
                : String.format(Locale.ROOT, "frame p50 %.2f / p99 %.2f / max %.2f ms", f.p50(), f.p99(), f.max());
        String tick = t == null || t.count() == 0 ? "tick n/a" : String.format(Locale.ROOT, "tick p50 %.2f / p99 %.2f ms", t.p50(), t.p99());
        return "Bench: " + frame + ", " + tick + ". Saved " + file + ".";
    }
}
