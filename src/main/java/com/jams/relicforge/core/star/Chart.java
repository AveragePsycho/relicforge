package com.jams.relicforge.core.star;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Starchart relic's sky map (cornerstone 37, core.rite.StarchartRite), kept on its stack: the stars charted (in the
 * order they were found), the constellations drawn between them, the draft being drawn on the panel, and which
 * constellation casts call. Pure and immutable.
 */
public record Chart(List<Integer> stars, List<Constellation> constellations, List<Integer> draft, int selected) {
    public static final Chart EMPTY = new Chart(List.of(), List.of(), List.of(), 0);
    /** Names a constellation of at least {@link #NAMED_AT} stars may take (Fabled up). */
    public static final List<String> NAMES = List.of("heron", "lantern", "anvil", "wolf", "ship", "crown_of_thorns", "spindle", "hare", "forge",
            "serpent", "bell", "key");
    public static final int NAMED_AT = 5;

    /** A drawn constellation: its stars in the order of its line, whether the line closes, its name ("" for none). */
    public record Constellation(List<Integer> stars, boolean closed, String name) {
        public Constellation {
            stars = List.copyOf(stars);
            name = name == null ? "" : name;
        }

        public Shape shape() {
            return Shape.of(stars.size(), closed && stars.size() >= 3);
        }

        public boolean named() {
            return !name.isEmpty();
        }

        /** Share of its stars above the horizon at {@code timeOfDay}. */
        public double upShare(float timeOfDay) {
            if (stars.isEmpty()) return 0;
            int n = 0;
            for (int s : stars) if (StarField.up(s, timeOfDay)) n++;
            return n / (double) stars.size();
        }
    }

    public Chart {
        List<Integer> s = new ArrayList<>();
        if (stars != null) for (Integer i : stars) if (i != null && i >= 0 && i < StarField.COUNT && !s.contains(i)) s.add(i);
        stars = List.copyOf(s);
        constellations = constellations == null ? List.of() : List.copyOf(constellations);
        List<Integer> d = new ArrayList<>();
        if (draft != null) for (Integer i : draft) if (i != null && s.contains(i) && !d.contains(i)) d.add(i);
        draft = List.copyOf(d);
        selected = constellations.isEmpty() ? 0 : Math.max(0, Math.min(constellations.size() - 1, selected));
    }

    public boolean charted(int star) {
        return stars.contains(star);
    }

    public Chart charting(int star) {
        if (charted(star) || star < 0 || star >= StarField.COUNT) return this;
        List<Integer> s = new ArrayList<>(stars);
        s.add(star);
        return new Chart(s, constellations, draft, selected);
    }

    /** Whether the star is in a constellation already (a star belongs to one at most). */
    public boolean linked(int star) {
        for (Constellation c : constellations) if (c.stars().contains(star)) return true;
        return false;
    }

    /** The draft with {@code star} added to (or taken from) its line. */
    public Chart drafting(int star, boolean in) {
        List<Integer> d = new ArrayList<>(draft);
        if (in && !d.contains(star) && charted(star) && !linked(star)) d.add(star);
        if (!in) d.remove(Integer.valueOf(star));
        return new Chart(stars, constellations, d, selected);
    }

    /**
     * The draft drawn as a constellation (if it has 2 to {@code maxStars} stars and there's room under
     * {@code maxConstellations}); named when it's big enough and {@code naming} (Fabled up).
     */
    public Chart drawn(boolean closed, int maxStars, int maxConstellations, boolean naming) {
        if (draft.size() < 2 || draft.size() > maxStars || constellations.size() >= maxConstellations) return this;
        String name = naming && draft.size() >= NAMED_AT ? nameFor(draft) : "";
        List<Constellation> c = new ArrayList<>(constellations);
        c.add(new Constellation(draft, closed, name));
        return new Chart(stars, c, List.of(), c.size() - 1);
    }

    public Chart erased(int i) {
        if (i < 0 || i >= constellations.size()) return this;
        List<Constellation> c = new ArrayList<>(constellations);
        c.remove(i);
        return new Chart(stars, c, draft, Math.min(selected, Math.max(0, c.size() - 1)));
    }

    public Chart selecting(int i) {
        return new Chart(stars, constellations, draft, i);
    }

    /** The chart cut to what a relic of these limits holds (after a rarity change). */
    public Chart fitted(int maxStars, int maxConstellations) {
        List<Constellation> c = new ArrayList<>();
        for (Constellation k : constellations) if (k.stars().size() <= maxStars && c.size() < maxConstellations) c.add(k);
        return c.size() == constellations.size() ? this : new Chart(stars, c, draft, selected);
    }

    public Constellation chosen() {
        return constellations.isEmpty() ? null : constellations.get(selected);
    }

    /** A name the stars themselves decide. */
    public static String nameFor(List<Integer> stars) {
        long h = 1469598103934665603L;
        for (int s : stars) h = (h ^ s) * 1099511628211L;
        return NAMES.get((int) Math.floorMod(h, NAMES.size()));
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stars", nums(stars));
        List<Object> cs = new ArrayList<>();
        for (Constellation c : constellations) {
            Map<String, Object> k = new LinkedHashMap<>();
            k.put("stars", nums(c.stars()));
            k.put("closed", c.closed());
            k.put("name", c.name());
            cs.add(k);
        }
        m.put("constellations", cs);
        m.put("draft", nums(draft));
        m.put("selected", (double) selected);
        return Json.write(m);
    }

    public static Chart fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Constellation> cs = new ArrayList<>();
            if (m.get("constellations") instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> k) cs.add(new Constellation(ints(k.get("stars")), Boolean.TRUE.equals(k.get("closed")),
                            k.get("name") == null ? "" : String.valueOf(k.get("name"))));
                }
            }
            return new Chart(ints(m.get("stars")), cs, ints(m.get("draft")), m.get("selected") instanceof Number n ? n.intValue() : 0);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static List<Object> nums(List<Integer> l) {
        List<Object> out = new ArrayList<>();
        for (int i : l) out.add((double) i);
        return out;
    }

    private static List<Integer> ints(Object o) {
        List<Integer> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) if (x instanceof Number n) out.add(n.intValue());
        return out;
    }
}
