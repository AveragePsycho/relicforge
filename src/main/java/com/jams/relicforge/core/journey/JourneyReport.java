package com.jams.relicforge.core.journey;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /relicforge journey report}: the funnel from every player's journey file. For each step, how many players got
 * there and the median hours online when they first did (steps filled in from old advancements count toward "got
 * there" but not the median); then where the hours went by dimension, and what killed people where.
 */
public final class JourneyReport {
    private JourneyReport() {}

    /** How many death causes the report lists. */
    static final int DEATH_ROWS = 10;

    /** One step's row: players who reached it, of whom {@code pre} before the log; median hours (NaN with none timed). */
    public record Row(JourneySteps.Step step, int reached, int pre, double medianHours) {}

    /** The whole report as numbers, before it's printed. */
    public record Report(int players, double medianHours, double totalHours, List<Row> funnel,
                         Map<String, Long> dimensionSeconds, Map<String, Integer> deaths, int deathTotal) {}

    /** Builds the report from each player's lines (any key per player: uuid or name). */
    public static Report build(Map<String, ? extends Collection<String>> byPlayer) {
        int players = byPlayer.size();
        List<Double> online = new ArrayList<>();
        Map<String, List<Double>> stepHours = new HashMap<>();
        Map<String, Integer> reached = new HashMap<>(), pre = new HashMap<>();
        Map<String, Long> dims = new HashMap<>();
        Map<String, Integer> deaths = new HashMap<>();
        int deathTotal = 0;
        for (Collection<String> lines : byPlayer.values()) {
            long on = 0;
            Map<String, Map<String, Object>> first = new LinkedHashMap<>();
            for (String line : lines) {
                Map<String, Object> m = JourneyJson.read(line);
                if (m.isEmpty()) continue;
                on = Math.max(on, JourneyJson.num(m, "on"));
                switch (JourneyJson.str(m, "t")) {
                    case JourneyLines.STEP -> first.putIfAbsent(JourneyJson.str(m, "id"), m);
                    case JourneyLines.DIM -> dims.merge(JourneyJson.str(m, "dim"), JourneyJson.num(m, "s"), Long::sum);
                    case JourneyLines.DEATH -> {
                        deathTotal++;
                        String by = JourneyJson.str(m, "by");
                        String key = JourneyJson.str(m, "cause") + (by.isEmpty() ? "" : " by " + by) + " in " + JourneyJson.str(m, "dim");
                        deaths.merge(key, 1, Integer::sum);
                    }
                    default -> {
                    }
                }
            }
            online.add(on / 3600.0);
            for (Map.Entry<String, Map<String, Object>> e : first.entrySet()) {
                reached.merge(e.getKey(), 1, Integer::sum);
                if (Boolean.TRUE.equals(e.getValue().get("pre"))) pre.merge(e.getKey(), 1, Integer::sum);
                else stepHours.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(JourneyJson.num(e.getValue(), "on") / 3600.0);
            }
        }
        List<Row> funnel = new ArrayList<>();
        for (JourneySteps.Step s : JourneySteps.all())
            funnel.add(new Row(s, reached.getOrDefault(s.id(), 0), pre.getOrDefault(s.id(), 0), median(stepHours.getOrDefault(s.id(), List.of()))));
        double total = 0;
        for (double h : online) total += h;
        return new Report(players, median(online), total, funnel, sortedDesc(dims), sortedDesc(deaths), deathTotal);
    }

    /** The report as lines for the command's output and report.txt. */
    public static List<String> lines(Report r) {
        List<String> out = new ArrayList<>();
        out.add(String.format(Locale.ROOT, "Journey report: %d players, median %s h online each, %s h in all.", r.players(), hours(r.medianHours()), hours(r.totalHours())));
        out.add("Funnel (players who got there, median hours online when they first did):");
        for (Row row : r.funnel()) {
            String share = r.players() == 0 ? "" : String.format(Locale.ROOT, " (%d%%)", Math.round(100.0 * row.reached() / r.players()));
            String when = Double.isNaN(row.medianHours()) ? "" : ", " + hours(row.medianHours()) + " h";
            String before = row.pre() == 0 ? "" : ", " + row.pre() + " before the log";
            out.add("  " + row.step().label() + ": " + row.reached() + "/" + r.players() + share + when + before);
        }
        long dimTotal = 0;
        for (long s : r.dimensionSeconds().values()) dimTotal += s;
        if (dimTotal > 0) {
            out.add("Time by dimension:");
            for (Map.Entry<String, Long> e : r.dimensionSeconds().entrySet())
                out.add(String.format(Locale.ROOT, "  %s: %s h (%d%%)", e.getKey(), hours(e.getValue() / 3600.0), Math.round(100.0 * e.getValue() / dimTotal)));
        }
        out.add("Deaths: " + r.deathTotal() + (r.deathTotal() == 0 ? "" : ", most common:"));
        int n = 0;
        for (Map.Entry<String, Integer> e : r.deaths().entrySet()) {
            if (n++ >= DEATH_ROWS) break;
            out.add("  " + e.getKey() + ": " + e.getValue());
        }
        return out;
    }

    static String hours(double h) {
        return Double.isNaN(h) ? "-" : String.format(Locale.ROOT, "%.1f", h);
    }

    /** The median, or NaN for none. */
    public static double median(List<Double> values) {
        if (values.isEmpty()) return Double.NaN;
        List<Double> v = new ArrayList<>(values);
        v.sort(null);
        int mid = v.size() / 2;
        return v.size() % 2 == 1 ? v.get(mid) : (v.get(mid - 1) + v.get(mid)) / 2;
    }

    private static <V extends Comparable<V>> Map<String, V> sortedDesc(Map<String, V> m) {
        List<Map.Entry<String, V>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> {
            int c = b.getValue().compareTo(a.getValue());
            return c != 0 ? c : a.getKey().compareTo(b.getKey());
        });
        Map<String, V> out = new LinkedHashMap<>();
        for (Map.Entry<String, V> e : l) out.put(e.getKey(), e.getValue());
        return out;
    }
}
