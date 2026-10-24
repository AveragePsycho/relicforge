package com.jams.relicforge.core.atlas;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An Atlas relic's map, kept on its stack (core.rite.AtlasRite): the places inked on it (landmarks you can act on from
 * anywhere in their dimension), the inks it has found, which mark or charted creature the pen rests on and which order
 * a cast gives it. The regions it has charted are counted here; which ones they are lives with the world (atlas.AtlasCharts),
 * since there can be thousands. Immutable: every change returns a new map.
 *
 * @param marks    the landmarks, oldest first
 * @param inks     the special inks found by charting where they lie (plain ink is always there)
 * @param selected what the pen rests on: {@code m:<id>} a landmark, {@code c:<uuid>} a charted creature, "" nothing
 * @param order    what a cast does to it ({@link #STORM}, {@link #TRAP}, {@link #FOLD}, {@link #LEVEL}, {@link #RAISE})
 * @param ink      the ink new marks are drawn in
 * @param charted  regions explored with the relic on
 * @param next     the next landmark's id
 */
public record AtlasMap(List<Landmark> marks, Set<String> inks, String selected, String order, String ink, int charted, int next) {
    public static final String STORM = "storm", TRAP = "trap", FOLD = "fold", LEVEL = "level", RAISE = "raise";
    public static final List<String> ORDERS = List.of(STORM, TRAP, FOLD, LEVEL, RAISE);
    /** Inks: plain, and three found where the world keeps its secrets (a structure, the Backrooms, a Blight Hold or the Annex). */
    public static final String PLAIN = "plain", RUIN = "ruin", LIMINAL = "liminal", BLIGHT = "blight";
    public static final List<String> INKS = List.of(PLAIN, RUIN, LIMINAL, BLIGHT);

    public static final AtlasMap NEW = new AtlasMap(List.of(), Set.of(), "", STORM, PLAIN, 0, 1);

    public AtlasMap {
        marks = List.copyOf(marks);
        inks = Set.copyOf(inks);
    }

    /**
     * A place inked on the map.
     *
     * @param id        its own number, so a selection survives others being rubbed out
     * @param dimension where it lies
     * @param biome     the biome it lies in, its name on the page
     * @param ink       which ink it was drawn in
     * @param trapUntil game time a trap set on it gives up waiting (0: none)
     */
    public record Landmark(int id, String dimension, int x, int y, int z, String biome, String ink, long trapUntil) {
        public boolean trapped(long now) {
            return trapUntil > now;
        }

        Landmark withTrap(long until) {
            return new Landmark(id, dimension, x, y, z, biome, ink, until);
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", (double) id);
            m.put("dim", dimension);
            m.put("x", (double) x);
            m.put("y", (double) y);
            m.put("z", (double) z);
            m.put("biome", biome);
            m.put("ink", ink);
            if (trapUntil > 0) m.put("trap", (double) trapUntil);
            return m;
        }

        static Landmark fromMap(Map<?, ?> m) {
            return new Landmark((int) num(m.get("id")), str(m.get("dim")), (int) num(m.get("x")), (int) num(m.get("y")), (int) num(m.get("z")),
                    str(m.get("biome")), INKS.contains(str(m.get("ink"))) ? str(m.get("ink")) : PLAIN, (long) num(m.get("trap")));
        }
    }

    // --- reading ----------------------------------------------------------------------------------

    public Landmark mark(int id) {
        for (Landmark l : marks) if (l.id() == id) return l;
        return null;
    }

    /** The landmark the pen rests on, or null (nothing, or a creature). */
    public Landmark selectedMark() {
        if (!selected.startsWith("m:")) return null;
        try {
            return mark(Integer.parseInt(selected.substring(2)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The charted creature the pen rests on (its UUID as text), or null. */
    public String selectedCreature() {
        return selected.startsWith("c:") ? selected.substring(2) : null;
    }

    /** The inks a new mark can be drawn in: plain, and every one found. */
    public List<String> usableInks() {
        List<String> out = new ArrayList<>();
        for (String i : INKS) if (i.equals(PLAIN) || inks.contains(i)) out.add(i);
        return out;
    }

    // --- changing --------------------------------------------------------------------------------

    /**
     * Inks a new landmark, the pen moving onto it; null when the map is full.
     *
     * @param capacity how many it holds now (AtlasSpec#capacity)
     */
    public AtlasMap ink(String dimension, int x, int y, int z, String biome, int capacity) {
        if (marks.size() >= capacity) return null;
        List<Landmark> out = new ArrayList<>(marks);
        String with = usableInks().contains(ink) ? ink : PLAIN;
        out.add(new Landmark(next, dimension, x, y, z, biome, with, 0));
        return new AtlasMap(out, inks, "m:" + next, order, ink, charted, next + 1);
    }

    /** Rubs a landmark out (and the pen off it). */
    public AtlasMap erase(int id) {
        List<Landmark> out = new ArrayList<>(marks);
        out.removeIf(l -> l.id() == id);
        return new AtlasMap(out, inks, selected.equals("m:" + id) ? "" : selected, order, ink, charted, next);
    }

    public AtlasMap select(String what) {
        return new AtlasMap(marks, inks, what == null ? "" : what, order, ink, charted, next);
    }

    public AtlasMap withOrder(String o) {
        return ORDERS.contains(o) ? new AtlasMap(marks, inks, selected, o, ink, charted, next) : this;
    }

    public AtlasMap withInk(String i) {
        return usableInks().contains(i) ? new AtlasMap(marks, inks, selected, order, i, charted, next) : this;
    }

    /** An ink found by charting where it lies; this map if it already had it. */
    public AtlasMap found(String i) {
        if (!INKS.contains(i) || i.equals(PLAIN) || inks.contains(i)) return this;
        Set<String> out = new LinkedHashSet<>(inks);
        out.add(i);
        return new AtlasMap(marks, out, selected, order, ink, charted, next);
    }

    public AtlasMap withCharted(int regions) {
        return regions == charted ? this : new AtlasMap(marks, inks, selected, order, ink, Math.max(0, regions), next);
    }

    /** A trap set on a landmark until {@code until}; this map if there's no such landmark. */
    public AtlasMap trap(int id, long until) {
        List<Landmark> out = new ArrayList<>();
        boolean found = false;
        for (Landmark l : marks) {
            if (l.id() == id) {
                out.add(l.withTrap(until));
                found = true;
            } else out.add(l);
        }
        return found ? new AtlasMap(out, inks, selected, order, ink, charted, next) : this;
    }

    /** More landmarks than the map now holds (a modifier lost in forging): the newest go. */
    public AtlasMap fit(int capacity) {
        if (marks.size() <= capacity) return this;
        AtlasMap m = this;
        while (m.marks.size() > capacity) m = m.erase(m.marks.get(m.marks.size() - 1).id());
        return m;
    }

    // --- saving -----------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> ls = new ArrayList<>();
        for (Landmark l : marks) ls.add(l.toMap());
        m.put("marks", ls);
        m.put("inks", new ArrayList<>(inks));
        m.put("selected", selected);
        m.put("order", order);
        m.put("ink", ink);
        m.put("charted", (double) charted);
        m.put("next", (double) next);
        return Json.write(m);
    }

    public static AtlasMap fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Landmark> marks = new ArrayList<>();
            if (m.get("marks") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> lm) marks.add(Landmark.fromMap(lm));
            Set<String> inks = new LinkedHashSet<>();
            if (m.get("inks") instanceof List<?> l) for (Object o : l) if (INKS.contains(String.valueOf(o))) inks.add(String.valueOf(o));
            String order = ORDERS.contains(str(m.get("order"))) ? str(m.get("order")) : STORM;
            String ink = INKS.contains(str(m.get("ink"))) ? str(m.get("ink")) : PLAIN;
            int next = Math.max((int) num(m.get("next")), marks.stream().mapToInt(Landmark::id).max().orElse(0) + 1);
            return new AtlasMap(marks, inks, str(m.get("selected")), order, ink, (int) num(m.get("charted")), next);
        } catch (RuntimeException e) {
            return NEW;
        }
    }

    static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
