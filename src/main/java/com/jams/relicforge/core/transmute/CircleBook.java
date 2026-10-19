package com.jams.relicforge.core.transmute;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A transmutation relic's circle book, kept on the relic: the cornerstone's collection, like the ossuary is
 * necromancy's. It holds the shapes the relic has learned, the circles drawn from them (one ready at a time),
 * the insight it has to learn more with, its codex (how often it has transmuted each ground: a new ground teaches,
 * and twelve uses master it) and, at Mythic, the parts of its bearer its forbidden circles took.
 *
 * <p>Immutable: every change returns a new book.
 *
 * @param known    shapes learned, by id
 * @param circles  the drawn circles, one per slot ({@link Circle#EMPTY} for none)
 * @param selected the slot that casts
 * @param insight  unspent insight
 * @param codex    uses per ground id
 * @param tolls    tolls taken, by id
 */
public record CircleBook(List<String> known, List<Circle> circles, int selected, int insight, Map<String, Integer> codex,
                         List<String> tolls) {
    public CircleBook {
        known = List.copyOf(known);
        circles = List.copyOf(circles);
        codex = Map.copyOf(codex);
        tolls = List.copyOf(tolls);
        insight = Math.max(0, Math.min(TransmuteSpec.MAX_INSIGHT, insight));
        selected = circles.isEmpty() ? 0 : Math.max(0, Math.min(circles.size() - 1, selected));
    }

    public boolean knows(Shape s) {
        return known.contains(s.id());
    }

    /** The circle that casts, or {@link Circle#EMPTY}. */
    public Circle ready() {
        return circles.isEmpty() ? Circle.EMPTY : circles.get(selected);
    }

    public int uses(Ground g) {
        return codex.getOrDefault(g.id(), 0);
    }

    public boolean mastered(Ground g) {
        return uses(g) >= TransmuteSpec.MASTERY;
    }

    /** The same book fitted to {@code spec}: as many slots as it allows, circles no bigger than it allows. */
    public CircleBook fit(TransmuteSpec spec) {
        List<Circle> cs = new ArrayList<>();
        for (int i = 0; i < spec.slots(); i++) {
            Circle c = i < circles.size() ? circles.get(i) : Circle.EMPTY;
            if (!c.empty() && (!known.contains(c.shape()) || c.size() > spec.maxSize())) c = c.size() > spec.maxSize() && known.contains(c.shape())
                    ? c.withSize(spec.maxSize()) : Circle.EMPTY;
            cs.add(c);
        }
        return new CircleBook(known, cs, selected, insight, codex, tolls);
    }

    /** What one transmutation of {@code g} taught: the book after, and the insight gained (new or mastered ground). */
    public record Studied(CircleBook book, int gained, boolean firstTime, boolean masteredNow) {}

    public Studied used(Ground g) {
        int before = uses(g);
        Map<String, Integer> c = new LinkedHashMap<>(codex);
        c.put(g.id(), Math.min(999, before + 1));
        boolean first = before == 0, master = before + 1 == TransmuteSpec.MASTERY;
        int gained = (first ? TransmuteSpec.STUDY_INSIGHT : 0) + (master ? TransmuteSpec.MASTER_INSIGHT : 0);
        return new Studied(new CircleBook(known, circles, selected, insight + gained, c, tolls), gained, first, master);
    }

    public CircleBook withInsight(int n) {
        return new CircleBook(known, circles, selected, n, codex, tolls);
    }

    /** The next drawn circle after the ready one (wrapping), as the ready one; itself if no other is drawn. */
    public CircleBook next() {
        for (int k = 1; k <= circles.size(); k++) {
            int i = (selected + k) % circles.size();
            if (!circles.get(i).empty()) return new CircleBook(known, circles, i, insight, codex, tolls);
        }
        return this;
    }

    public CircleBook select(int slot) {
        return new CircleBook(known, circles, slot, insight, codex, tolls);
    }

    public CircleBook draw(int slot, Circle circle) {
        if (slot < 0 || slot >= circles.size()) return this;
        List<Circle> cs = new ArrayList<>(circles);
        cs.set(slot, circle);
        return new CircleBook(known, cs, selected, insight, codex, tolls);
    }

    /**
     * Learns {@code shape} for its insight, and for a forbidden one, the next part of the bearer ({@code toll}).
     * Unchanged if it's known already or the insight isn't there.
     */
    public CircleBook learn(Shape shape, Toll toll) {
        if (knows(shape) || insight < shape.insight) return this;
        List<String> k = new ArrayList<>(known);
        k.add(shape.id());
        List<String> t = new ArrayList<>(tolls);
        if (shape.forbidden() && toll != null) t.add(toll.id());
        return new CircleBook(k, circles, selected, insight - shape.insight, codex, t);
    }

    /** The part a forbidden circle learned next would take, or null when every part is gone. */
    public Toll nextToll(long seed) {
        for (Toll t : Toll.order(seed)) if (!tolls.contains(t.id())) return t;
        return null;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("known", new ArrayList<Object>(known));
        List<Object> cs = new ArrayList<>();
        for (Circle c : circles) cs.add(c.encode());
        m.put("circles", cs);
        m.put("selected", (double) selected);
        m.put("insight", (double) insight);
        Map<String, Object> cx = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(codex).entrySet()) cx.put(e.getKey(), (double) e.getValue());
        m.put("codex", cx);
        if (!tolls.isEmpty()) m.put("tolls", new ArrayList<Object>(tolls));
        return Json.write(m);
    }

    /** The book in {@code text}, or null when there is none (or it can't be read). */
    public static CircleBook fromJson(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<String> known = new ArrayList<>();
            if (m.get("known") instanceof List<?> l) for (Object o : l) if (o instanceof String s && Shape.byId(s).isPresent()) known.add(s);
            List<Circle> cs = new ArrayList<>();
            if (m.get("circles") instanceof List<?> l) for (Object o : l) cs.add(Circle.decode(o instanceof String s ? s : ""));
            Map<String, Integer> codex = new LinkedHashMap<>();
            if (m.get("codex") instanceof Map<?, ?> cx) {
                for (Map.Entry<?, ?> e : cx.entrySet()) {
                    if (e.getValue() instanceof Number n && Ground.byId(String.valueOf(e.getKey())).isPresent()) codex.put(String.valueOf(e.getKey()), n.intValue());
                }
            }
            List<String> tolls = new ArrayList<>();
            if (m.get("tolls") instanceof List<?> l) for (Object o : l) if (o instanceof String s && Toll.byId(s).isPresent()) tolls.add(s);
            int sel = m.get("selected") instanceof Number n ? n.intValue() : 0;
            int insight = m.get("insight") instanceof Number n ? n.intValue() : 0;
            return new CircleBook(known, cs, sel, insight, codex, tolls);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
