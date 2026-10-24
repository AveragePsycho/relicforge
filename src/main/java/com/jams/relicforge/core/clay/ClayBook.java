package com.jams.relicforge.core.clay;

import com.jams.relicforge.core.data.Json;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Clay Art relic carries (core.rite.ClayArtRite), kept on its stack: the sculpture book (each design sculpted, at
 * the best quality it was fired at), the clay in the pouch and any shard mixed into it, the readied design, the design on
 * the sculpting board ({@link ClaySculpt}), and when the last self-portrait was made. Pure and immutable.
 *
 * <p>The rules:
 * <ul>
 *   <li>A design is sculpted on the panel's board ({@link ClaySculpt}): its clay is taken from the pouch when the lump goes
 *       on the board (and given back if it's put down unfired), and it's matched against the silhouette when it's
 *       fired ({@link #fire}), by hand or when it dries. Firing keeps the better of the old and new quality. Dampening
 *       the clay takes {@link #DAMPEN_CLAY} from the pouch for {@link #DAMPEN} more touches.</li>
 *   <li>Loosing a figure spends its clay ({@link #spend}); clay mixed with a shard lends the shard's element to the next
 *       {@link #MIX_CHARGES} figures.</li>
 *   <li>A self-portrait rests a day ({@link ClaySpec#portraitCd}).</li>
 * </ul>
 */
public record ClayBook(Map<String, Double> designs, int clay, String element, int mixed, String readied, ClaySculpt sculpt,
                       long portraitAt) {

    public static final ClayBook EMPTY = new ClayBook(Map.of(), 0, "", 0, ClayDesign.SPARROW.id(), null, Long.MIN_VALUE / 2);
    /** Touches a dampening buys, and the clay it takes. */
    public static final int DAMPEN = 3, DAMPEN_CLAY = 1;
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
        if (sculpt != null && sculpt.designOf() == null) sculpt = null;
    }

    /** Fitted to {@code spec}: no more clay than the pouch holds, nothing readied or on the board its book lacks. */
    public ClayBook fitted(ClaySpec spec) {
        ClayDesign r = ClayDesign.byId(readied);
        String keep = r != null && spec.has(r) ? readied : ClayDesign.SPARROW.id();
        ClaySculpt board = sculpt != null && spec.has(sculpt.designOf()) ? sculpt : null;
        return new ClayBook(designs, Math.min(clay, spec.pouch()), element, mixed, keep, board, portraitAt);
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
        return new ClayBook(designs, clay - spec.cost(d), element, Math.max(0, mixed - 1), readied, sculpt,
                d == ClayDesign.PORTRAIT ? now : portraitAt);
    }

    /** {@code amount} clay kneaded or dug in, up to the pouch. */
    public ClayBook withClay(int amount, ClaySpec spec) {
        return new ClayBook(designs, Math.min(spec.pouch(), clay + Math.max(0, amount)), element, mixed, readied, sculpt, portraitAt);
    }

    /** Room left in the pouch. */
    public int room(ClaySpec spec) {
        return Math.max(0, spec.pouch() - clay);
    }

    /** A shard of {@code e} mixed in: the next {@link #MIX_CHARGES} figures burst with it. */
    public ClayBook mixedWith(String e) {
        return new ClayBook(designs, clay, e, MIX_CHARGES, readied, sculpt, portraitAt);
    }

    public ClayBook withReadied(ClayDesign d) {
        return new ClayBook(designs, clay, element, mixed, d.id(), sculpt, portraitAt);
    }

    // --- the sculpting board -------------------------------------------------------------------------------

    /** The design on the board, or "". */
    public String sculpting() {
        return sculpt == null ? "" : sculpt.design();
    }

    /** Whether a lump for {@code d} can go on the board: the pouch holds its clay (counting what's on the board now). */
    public boolean canSculpt(ClayDesign d, ClaySpec spec) {
        return sculpt == null || !d.id().equals(sculpt.design()) ? clay + onBoard(spec) >= spec.cost(d) : false;
    }

    /** Clay on the board now (given back if it's put down). */
    private int onBoard(ClaySpec spec) {
        return sculpt == null ? 0 : spec.cost(sculpt.designOf());
    }

    /**
     * A fresh lump on the board for {@code d}, its clay taken from the pouch; whatever was on the board is put down first.
     * Unchanged if {@code d} is already on it or the pouch is short.
     */
    public ClayBook sculpt(ClayDesign d, ClaySpec spec) {
        if (!spec.has(d) || !canSculpt(d, spec)) return this;
        ClayBook b = putDown(spec);
        return new ClayBook(designs, b.clay - spec.cost(d), element, mixed, readied, ClaySculpt.start(d, spec.wet(d)), portraitAt);
    }

    /** A touch on the board; if it dries the clay, the sculpture fires as it stands. */
    public Worked touch(int row, int col, ClaySpec spec) {
        if (sculpt == null) return new Worked(this, ClaySculpt.Touch.NONE, false);
        ClaySculpt.Step step = sculpt.touch(row, col);
        ClayBook b = withSculpt(step.after());
        if (step.touch() != ClaySculpt.Touch.NONE && step.after().set()) return new Worked(b.fire(spec), step.touch(), true);
        return new Worked(b, step.touch(), false);
    }

    /** What a touch on the board came to: the book after, what it did, and whether the clay dried and fired. */
    public record Worked(ClayBook after, ClaySculpt.Touch touch, boolean fired) {}

    public ClayBook withSculpt(ClaySculpt s) {
        return new ClayBook(designs, clay, element, mixed, readied, s, portraitAt);
    }

    /** The board's clay squashed back into its lump. */
    public ClayBook squash() {
        return sculpt == null ? this : withSculpt(sculpt.squashed());
    }

    /** Whether the board's clay can be dampened: something on it, not at its fullest, and the pouch holds the clay. */
    public boolean canDampen(ClaySpec spec) {
        return sculpt != null && !sculpt.set() && sculpt.wet() < spec.wet(sculpt.designOf()) && clay >= DAMPEN_CLAY;
    }

    /** The board's clay dampened: {@link #DAMPEN} more touches, no more than it started with, for {@link #DAMPEN_CLAY} clay. */
    public ClayBook dampen(ClaySpec spec) {
        if (!canDampen(spec)) return this;
        return new ClayBook(designs, clay - DAMPEN_CLAY, element, mixed, readied, sculpt.dampened(DAMPEN, spec.wet(sculpt.designOf())), portraitAt);
    }

    /** The board put away unfired, its clay back in the pouch (the pouch may run over until it's next fitted). */
    public ClayBook putDown(ClaySpec spec) {
        if (sculpt == null) return this;
        return new ClayBook(designs, clay + onBoard(spec), element, mixed, readied, null, portraitAt);
    }

    /** What firing the board now would come to, for the relic's {@code spec}: 0 with nothing on it. */
    public double firing(ClaySpec spec) {
        return sculpt == null ? 0 : spec.quality(sculpt.match());
    }

    /** The board fired: the design enters the book at the better of its old and new quality, readied; the board is cleared. */
    public ClayBook fire(ClaySpec spec) {
        if (sculpt == null) return this;
        Map<String, Double> m = new LinkedHashMap<>(designs);
        m.merge(sculpt.design(), firing(spec), Math::max);
        return new ClayBook(m, clay, element, mixed, sculpt.design(), null, portraitAt);
    }

    /** The colour a figure's clay takes: plain, or tinted by the element mixed in. */
    public static int tint(String element) {
        if (element == null || element.isEmpty()) return ClayPanel.CLAY_RGB;
        int a = ClayPanel.CLAY_RGB, b = com.jams.relicforge.core.element.ElementBook.color(element);
        double t = 0.55;
        int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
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
        if (sculpt != null) m.put("sculpt", sculpt.toMap());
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
            return new ClayBook(d, num(m, "clay"), str(m, "element"), num(m, "mixed"), str(m, "readied"), ClaySculpt.fromMap(m.get("sculpt")),
                    parseLong(m.get("portrait_at"), Long.MIN_VALUE / 2));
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
