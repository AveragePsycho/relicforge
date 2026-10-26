package com.jams.relicforge.core.rune.works;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A writ's three scores (design automation/writ-language, "Three scores, no winner"): ink per item, items a minute and
 * cells used, kept for every writ a crew has cut for a module kind and shown on the Works page as three small charts
 * like Opus Magnum's, each with this writ's place marked. No score wins: the cheapest writ is seldom the fastest or the
 * smallest. Pure.
 */
public final class WritScore {
    private WritScore() {}

    /** Bars to a chart. */
    public static final int BINS = 8;
    /** Seconds (cycles) a writ runs unchanged before it's scored. */
    public static final int SETTLE = 60;
    /** Writs kept for each carver and module kind (the oldest go first). */
    public static final int KEPT = 24;
    public static final String INK = "ink", RATE = "rate", CELLS = "cells";
    public static final List<String> METRICS = List.of(INK, RATE, CELLS);

    /**
     * One writ's scores: which writ ({@link #hash}), who cut it, and its best Mana per item, best items a minute and the
     * cells it uses.
     */
    public record Score(long writ, UUID owner, double ink, int rate, int cells) {
        /** The better of each score from this and a later run of the same writ. */
        public Score best(Score later) {
            return new Score(writ, owner, Math.min(ink, later.ink), Math.max(rate, later.rate), later.cells);
        }

        double value(String metric) {
            return switch (metric) {
                case INK -> ink;
                case RATE -> rate;
                default -> cells;
            };
        }
    }

    /** Which writ this is: its cells' strokes (encoded, by cell), its great glyphs and its stamped cells. */
    public static long hash(Map<Long, String> cells, Collection<Long> great, Collection<Long> stamped) {
        long h = 1125899906842597L;
        for (Map.Entry<Long, String> e : new java.util.TreeMap<>(cells).entrySet()) {
            h = 31 * h + e.getKey();
            h = 31 * h + e.getValue().hashCode();
        }
        for (long k : new java.util.TreeSet<>(great)) h = 37 * h + k;
        for (long k : new java.util.TreeSet<>(stamped)) h = 41 * h + k;
        return h;
    }

    /** One chart: the bars (how many writs fall in each), the range, and this writ's bar and value (-1 and NaN: not scored). */
    public record Chart(String metric, int[] bars, double lo, double hi, int mine, double value) {}

    /** The bar {@code v} falls in, of {@link #BINS} over {@code lo} to {@code hi}. */
    public static int bin(double v, double lo, double hi) {
        if (hi <= lo) return 0;
        return Math.max(0, Math.min(BINS - 1, (int) ((v - lo) / (hi - lo) * BINS)));
    }

    /** The three charts for {@code crew}'s writs, with {@code mine} (null: not scored yet) marked. */
    public static List<Chart> charts(List<Score> crew, Score mine) {
        List<Score> all = new ArrayList<>(crew);
        if (mine != null && all.stream().noneMatch(s -> s.writ() == mine.writ() && s.owner().equals(mine.owner()))) all.add(mine);
        List<Chart> out = new ArrayList<>();
        for (String metric : METRICS) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (Score s : all) {
                lo = Math.min(lo, s.value(metric));
                hi = Math.max(hi, s.value(metric));
            }
            if (all.isEmpty()) lo = hi = 0;
            // A little room above the top so the best writ isn't alone in a sliver of a bar.
            hi = hi + (hi - lo) * 1e-9;
            int[] bars = new int[BINS];
            for (Score s : all) bars[bin(s.value(metric), lo, hi)]++;
            out.add(mine == null ? new Chart(metric, bars, lo, hi, -1, Double.NaN)
                    : new Chart(metric, bars, lo, hi, bin(mine.value(metric), lo, hi), mine.value(metric)));
        }
        return out;
    }

    /** The charts as the page sends them: "metric:lo:hi:mine:value:b0,b1,..." joined by "|". */
    public static String encode(List<Chart> charts) {
        List<String> parts = new ArrayList<>();
        for (Chart c : charts) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < c.bars().length; i++) b.append(i == 0 ? "" : ",").append(c.bars()[i]);
            parts.add(c.metric() + ":" + c.lo() + ":" + c.hi() + ":" + c.mine() + ":" + c.value() + ":" + b);
        }
        return String.join("|", parts);
    }

    /** {@link #encode}'s charts back; a malformed one is left out. */
    public static List<Chart> decode(String data) {
        List<Chart> out = new ArrayList<>();
        if (data == null || data.isEmpty()) return out;
        for (String part : data.split("\\|")) {
            String[] f = part.split(":");
            if (f.length != 6) continue;
            try {
                String[] bs = f[5].split(",");
                int[] bars = new int[bs.length];
                for (int i = 0; i < bs.length; i++) bars[i] = Integer.parseInt(bs[i]);
                out.add(new Chart(f[0], bars, Double.parseDouble(f[1]), Double.parseDouble(f[2]), Integer.parseInt(f[3]), Double.parseDouble(f[4])));
            } catch (NumberFormatException e) {
                // skip it
            }
        }
        return out;
    }

    /** A chart's value as its label shows it: Mana per item to two places, the rest whole. */
    public static String shown(String metric, double v) {
        if (Double.isNaN(v)) return "-";
        return INK.equals(metric) ? String.format(java.util.Locale.ROOT, "%.2f", v) : String.valueOf(Math.round(v));
    }
}
