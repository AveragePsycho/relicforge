package com.jams.relicforge.core.clay;

import com.jams.relicforge.core.data.Json;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Clay Art relic carries (core.rite.ClayArtRite), kept on its stack: the sculpture book (each design sculpted, at
 * the best quality it was fired at), the clay in the pouch and any shard mixed into it, the readied design, the figure on
 * the sculpting grid, and when the last self-portrait was made. Pure and immutable.
 *
 * <p>The rules:
 * <ul>
 *   <li>A design is sculpted on the panel's grid: cells pressed in or smoothed out, matched against its silhouette when
 *       it's fired ({@link #fire}). Firing keeps the better of the old and new quality, and costs nothing.</li>
 *   <li>Loosing a figure spends its clay ({@link #spend}); clay mixed with a shard lends the shard's element to the next
 *       {@link #MIX_CHARGES} figures.</li>
 *   <li>A self-portrait rests a day ({@link ClaySpec#portraitCd}).</li>
 * </ul>
 */
public record ClayBook(Map<String, Double> designs, int clay, String element, int mixed, String readied, String sculpting, long grid,
                       long portraitAt) {

    public static final ClayBook EMPTY = new ClayBook(Map.of(), 0, "", 0, ClayDesign.SPARROW.id(), "", 0, Long.MIN_VALUE / 2);
    /** Figures a shard's element lasts for. */
    public static final int MIX_CHARGES = 6;
    /** Clay a clay ball and a clay block give, kneaded in; and what a clay block (or mud, terracotta) dug out gives. */
    public static final int BALL = 1, BLOCK = 4, DUG_CLAY = 4, DUG_OTHER = 2;

    public ClayBook {
        Map<String, Double> d = new LinkedHashMap<>();
        if (designs != null) designs.forEach((k, v) -> {
            if (ClayDesign.byId(k) != null && v != null) d.put(k, Math.max(0, Math.min(1, v)));
        });
        designs = Collections.unmodifiableMap(d);
        clay = Math.max(0, clay);
        element = element == null ? "" : element;
        mixed = element.isEmpty() ? 0 : Math.max(0, mixed);
        if (mixed == 0) element = "";
        readied = ClayDesign.byId(readied) == null ? ClayDesign.SPARROW.id() : readied;
        sculpting = sculpting == null || ClayDesign.byId(sculpting) == null ? "" : sculpting;
        grid = sculpting.isEmpty() ? 0 : grid & ((1L << (ClayDesign.GRID * ClayDesign.GRID)) - 1);
    }

    /** Fitted to {@code spec}: no more clay than the pouch holds, nothing readied or on the grid its book lacks. */
    public ClayBook fitted(ClaySpec spec) {
        ClayDesign r = ClayDesign.byId(readied);
        String keep = r != null && spec.has(r) ? readied : ClayDesign.SPARROW.id();
        ClayDesign s = ClayDesign.byId(sculpting);
        String grid0 = s != null && spec.has(s) ? sculpting : "";
        return new ClayBook(designs, Math.min(clay, spec.pouch()), element, mixed, keep, grid0, grid, portraitAt);
    }

    public boolean sculpted(ClayDesign d) {
        return designs.containsKey(d.id());
    }

    public double quality(ClayDesign d) {
        return designs.getOrDefault(d.id(), 0.0);
    }

    public ClayDesign readiedDesign() {
        return ClayDesign.byId(readied);
    }

    /** Whether {@code d} could be loosed now: sculpted, enough clay, and a portrait rested. */
    public boolean ready(ClayDesign d, ClaySpec spec, long now) {
        if (d == null || !spec.has(d) || !sculpted(d) || clay < spec.cost(d)) return false;
        return d != ClayDesign.PORTRAIT || portraitReady(spec, now);
    }

    public boolean portraitReady(ClaySpec spec, long now) {
        return now - portraitAt >= spec.portraitCd();
    }

    /** Ticks until a portrait may be made again (0: now). */
    public long portraitIn(ClaySpec spec, long now) {
        return Math.max(0, spec.portraitCd() - (now - portraitAt));
    }

    /** {@code d}'s clay spent (and a mix charge), and the portrait's day begun if it was one. Its element: what was mixed, or "". */
    public ClayBook spend(ClayDesign d, ClaySpec spec, long now) {
        return new ClayBook(designs, clay - spec.cost(d), element, Math.max(0, mixed - 1), readied, sculpting, grid,
                d == ClayDesign.PORTRAIT ? now : portraitAt);
    }

    /** {@code amount} clay kneaded or dug in, up to the pouch. */
    public ClayBook withClay(int amount, ClaySpec spec) {
        return new ClayBook(designs, Math.min(spec.pouch(), clay + Math.max(0, amount)), element, mixed, readied, sculpting, grid, portraitAt);
    }

    /** Room left in the pouch. */
    public int room(ClaySpec spec) {
        return Math.max(0, spec.pouch() - clay);
    }

    /** A shard of {@code e} mixed in: the next {@link #MIX_CHARGES} figures burst with it. */
    public ClayBook mixedWith(String e) {
        return new ClayBook(designs, clay, e, MIX_CHARGES, readied, sculpting, grid, portraitAt);
    }

    public ClayBook withReadied(ClayDesign d) {
        return new ClayBook(designs, clay, element, mixed, d.id(), sculpting, grid, portraitAt);
    }

    // --- the sculpting grid ----------------------------------------------------------------------------------

    /** A fresh lump on the grid for {@code d} (or the same one kept, if it's already there). */
    public ClayBook sculpt(ClayDesign d) {
        if (d.id().equals(sculpting)) return this;
        return new ClayBook(designs, clay, element, mixed, readied, d.id(), 0, portraitAt);
    }

    /** Cell (row, col) pressed in, or smoothed out if it was clay. */
    public ClayBook press(int row, int col) {
        if (sculpting.isEmpty() || row < 0 || col < 0 || row >= ClayDesign.GRID || col >= ClayDesign.GRID) return this;
        return new ClayBook(designs, clay, element, mixed, readied, sculpting, grid ^ (1L << (row * ClayDesign.GRID + col)), portraitAt);
    }

    public boolean cell(int row, int col) {
        return (grid & (1L << (row * ClayDesign.GRID + col))) != 0;
    }

    /** The grid smoothed flat. */
    public ClayBook smooth() {
        return new ClayBook(designs, clay, element, mixed, readied, sculpting, 0, portraitAt);
    }

    /** The grid put away unfired. */
    public ClayBook putDown() {
        return new ClayBook(designs, clay, element, mixed, readied, "", 0, portraitAt);
    }

    /** What firing the grid now would come to, for the relic's {@code spec}: 0 with nothing on it. */
    public double firing(ClaySpec spec) {
        ClayDesign d = ClayDesign.byId(sculpting);
        return d == null || grid == 0 ? 0 : spec.quality(d.match(grid));
    }

    /** The grid fired: the design enters the book at the better of its old and new quality, readied; the grid is cleared. */
    public ClayBook fire(ClaySpec spec) {
        ClayDesign d = ClayDesign.byId(sculpting);
        if (d == null || grid == 0) return this;
        Map<String, Double> m = new LinkedHashMap<>(designs);
        m.merge(d.id(), firing(spec), Math::max);
        return new ClayBook(m, clay, element, mixed, d.id(), "", 0, portraitAt);
    }

    // --- saving ----------------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> d = new LinkedHashMap<>();
        designs.forEach((k, v) -> d.put(k, Math.round(v * 1000) / 1000.0));
        m.put("designs", d);
        m.put("clay", (double) clay);
        if (!element.isEmpty()) {
            m.put("element", element);
            m.put("mixed", (double) mixed);
        }
        m.put("readied", readied);
        if (!sculpting.isEmpty()) {
            m.put("sculpting", sculpting);
            m.put("grid", String.valueOf(grid));
        }
        if (portraitAt > Long.MIN_VALUE / 2) m.put("portrait_at", String.valueOf(portraitAt));
        return Json.write(m);
    }

    public static ClayBook fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Map<String, Double> d = new LinkedHashMap<>();
            if (m.get("designs") instanceof Map<?, ?> dm) dm.forEach((k, v) -> {
                if (v instanceof Number n) d.put(String.valueOf(k), n.doubleValue());
            });
            return new ClayBook(d, num(m, "clay"), str(m, "element"), num(m, "mixed"), str(m, "readied"), str(m, "sculpting"),
                    parseLong(m.get("grid"), 0), parseLong(m.get("portrait_at"), Long.MIN_VALUE / 2));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static long parseLong(Object o, long fallback) {
        try {
            return o instanceof String s ? Long.parseLong(s) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int num(Map<String, Object> m, String key) {
        return m.get(key) instanceof Number n ? n.intValue() : 0;
    }

    private static String str(Map<String, Object> m, String key) {
        return m.get(key) instanceof String s ? s : "";
    }

    /** Every design in {@code spec}'s book, in book order. */
    public static List<ClayDesign> book(ClaySpec spec) {
        List<ClayDesign> out = new java.util.ArrayList<>();
        for (ClayDesign d : ClayDesign.values()) if (spec.has(d)) out.add(d);
        return out;
    }
}
