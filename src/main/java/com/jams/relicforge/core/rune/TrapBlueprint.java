package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A kind of trap the world carves for itself (rf148), from {@code data/<ns>/relicforge/rune_trap/<id>.json}:
 * <pre>
 * { "spot": "floor",                 // floor (the top of a floor block), wall (chest or head height), ceiling
 *   "weight": 3,                     // how often it's picked among the traps a place allows
 *   "danger": [0, 4],                // the place dangers it turns up at (core.rune.TrapSite)
 *   "runes": ["pressure", "enemies", "emit|spike", "snare?0.3", "hidden?0.8"],
 *   "affinity": ["ground_eruption"], // nudges the focus relic rolled for it (as creature drops do)
 *   "links": [ { "spot": "wall", "count": [1, 2], "runes": ["hearing", "enemies", "bolt|emit"] } ],
 *   "hive": false }                  // true: only the Blight's Holds cut it (rf193), never the world's places
 * </pre>
 * Runes are ids in clause order. {@code a|b} carves one of them (whichever the focus can serve);
 * {@code x?0.3} carves x that often, a tenth more often for each step of danger. Links are more arrays
 * carved within a few blocks of it, facing it: a plate that signals, and the walls that hear.
 */
public record TrapBlueprint(String id, int weight, int minDanger, int maxDanger, Part main, List<Link> links, List<String> affinity, boolean hive) {
    public enum Spot {
        FLOOR, WALL, CEILING;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Spot byId(String id) {
            for (Spot s : values()) if (s.id().equals(id)) return s;
            return null;
        }
    }

    /** One array of a trap: where it's cut and its runes (slots as written). */
    public record Part(Spot spot, List<String> runes) {
        public Part {
            runes = List.copyOf(runes);
        }
    }

    /** Arrays carved near the main one: between {@code min} and {@code max} of them. */
    public record Link(Part part, int min, int max) {}

    /** One rune slot: the runes it may be, and how likely it is to be carved at all (1 for always). */
    public record Slot(List<String> options, double chance) {
        public static Slot parse(String text) {
            double chance = 1;
            int q = text.indexOf('?');
            if (q >= 0) {
                String c = text.substring(q + 1).trim();
                chance = c.isEmpty() ? 0.5 : Double.parseDouble(c);
                text = text.substring(0, q);
            }
            List<String> opts = new ArrayList<>();
            for (String o : text.split("\\|")) if (!o.isBlank()) opts.add(o.trim());
            if (opts.isEmpty()) throw new IllegalArgumentException("empty rune slot");
            return new Slot(List.copyOf(opts), Math.max(0, Math.min(1, chance)));
        }
    }

    public TrapBlueprint {
        links = List.copyOf(links);
        affinity = List.copyOf(affinity);
    }

    public boolean at(int danger) {
        return danger >= minDanger && danger <= maxDanger;
    }

    /** Reads one from its JSON. Throws IllegalArgumentException naming what's wrong. */
    public static TrapBlueprint read(String id, Map<String, Object> m) {
        Part main = part(id, m);
        int weight = m.get("weight") instanceof Number n ? n.intValue() : 1;
        int lo = 0, hi = 4;
        if (m.get("danger") instanceof List<?> d && d.size() == 2 && d.get(0) instanceof Number a && d.get(1) instanceof Number b) {
            lo = a.intValue();
            hi = b.intValue();
        }
        List<Link> links = new ArrayList<>();
        if (m.get("links") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> lm)) throw new IllegalArgumentException(id + ": a link must be an object");
                @SuppressWarnings("unchecked") Map<String, Object> link = (Map<String, Object>) lm;
                int min = 1, max = 1;
                if (link.get("count") instanceof List<?> c && c.size() == 2 && c.get(0) instanceof Number a && c.get(1) instanceof Number b) {
                    min = a.intValue();
                    max = b.intValue();
                } else if (link.get("count") instanceof Number n) {
                    min = max = n.intValue();
                }
                links.add(new Link(part(id, link), Math.max(0, min), Math.max(min, max)));
            }
        }
        List<String> affinity = new ArrayList<>();
        if (m.get("affinity") instanceof List<?> a) for (Object o : a) affinity.add(String.valueOf(o));
        return new TrapBlueprint(id, Math.max(0, weight), lo, hi, main, links, affinity, Boolean.TRUE.equals(m.get("hive")));
    }

    private static Part part(String id, Map<String, Object> m) {
        Spot spot = Spot.byId(String.valueOf(m.get("spot")));
        if (spot == null) throw new IllegalArgumentException(id + ": unknown spot " + m.get("spot"));
        List<String> runes = new ArrayList<>();
        if (m.get("runes") instanceof List<?> r) for (Object o : r) runes.add(String.valueOf(o));
        if (runes.isEmpty()) throw new IllegalArgumentException(id + ": no runes");
        for (String s : runes) {
            try {
                Slot.parse(s);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(id + ": bad rune slot " + s);
            }
        }
        return new Part(spot, runes);
    }
}
