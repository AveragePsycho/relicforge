package com.jams.relicforge.core.nullspace;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Nullspace relic's memory, kept on its stack (rf444): the Hush, every kind of thing its field has brought to a
 * stop and how often, and how the field is tuned. Like the ossuary it's what makes one Nullspace yours: a kind
 * stopped {@link NullSpec#know} times is <b>known</b>, and the field holds it harder, blunts its blows more and (if
 * you let it) sends its shots straight back. The Hush only keeps {@link NullSpec#hush} kinds; once full, a new kind
 * isn't learnt until you forget one on the panel, so what your field knows is your choice.
 *
 * @param entries kinds in the order first stopped
 * @param tune    what the field lets through and what points you set
 * @param last    the kind of the last point set (for "alternate")
 */
public record Hush(List<Entry> entries, Tune tune, NullRules.Point last) {
    public static final String ALTERNATE = "alternate";
    public static final List<String> NEXT = List.of("pull", "push", ALTERNATE);
    public static final Hush EMPTY = new Hush(List.of(), Tune.DEFAULT, NullRules.Point.PUSH);

    public Hush {
        entries = List.copyOf(entries);
    }

    /**
     * One kind of thing: its id ({@code minecraft:arrow}), its name's translation key and how many the field has
     * stopped (counted to {@link #CAP}).
     */
    public record Entry(String kind, String name, int count) {
        public boolean known(int know) {
            return count >= know;
        }
    }

    /** A count never climbs past this (nothing to gain, and the stack stays small). */
    public static final int CAP = 999;

    /**
     * @param allies   allies and their shots pass (on by default)
     * @param ownShots your own shots leave freely (on by default)
     * @param items    dropped items and experience pass, so you can still pick things up (on by default)
     * @param returns  known shots are sent back at whoever loosed them (on by default)
     * @param next     the point sneak-cast sets: "pull", "push" or "alternate"
     */
    public record Tune(boolean allies, boolean ownShots, boolean items, boolean returns, String next) {
        public static final Tune DEFAULT = new Tune(true, true, true, true, "pull");

        public Tune {
            if (!NEXT.contains(next)) next = "pull";
        }
    }

    public Entry entry(String kind) {
        for (Entry e : entries) if (e.kind().equals(kind)) return e;
        return null;
    }

    public boolean known(String kind, int know) {
        Entry e = entry(kind);
        return e != null && e.known(know);
    }

    public boolean full(int cap) {
        return entries.size() >= cap;
    }

    /** The Hush with {@code n} more stops of {@code kind}: a new kind only if there's room for it. */
    public Hush stopped(String kind, String name, int n, int cap) {
        List<Entry> out = new ArrayList<>(entries);
        for (int i = 0; i < out.size(); i++) {
            Entry e = out.get(i);
            if (e.kind().equals(kind)) {
                out.set(i, new Entry(kind, e.name(), Math.min(CAP, e.count() + n)));
                return new Hush(out, tune, last);
            }
        }
        if (out.size() >= cap || n <= 0) return this;
        out.add(new Entry(kind, name, Math.min(CAP, n)));
        return new Hush(out, tune, last);
    }

    public Hush forget(String kind) {
        List<Entry> out = new ArrayList<>(entries);
        out.removeIf(e -> e.kind().equals(kind));
        return new Hush(out, tune, last);
    }

    public Hush tuned(Tune t) {
        return new Hush(entries, t, last);
    }

    public Hush placed(NullRules.Point p) {
        return new Hush(entries, tune, p);
    }

    public int knownCount(int know) {
        int n = 0;
        for (Entry e : entries) if (e.known(know)) n++;
        return n;
    }

    // --- on the stack ---------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (Entry e : entries) {
            Map<String, Object> em = new LinkedHashMap<>();
            em.put("kind", e.kind());
            em.put("name", e.name());
            em.put("count", (double) e.count());
            list.add(em);
        }
        m.put("entries", list);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("allies", tune.allies());
        t.put("own", tune.ownShots());
        t.put("items", tune.items());
        t.put("returns", tune.returns());
        t.put("next", tune.next());
        m.put("tune", t);
        m.put("last", last.id());
        return Json.write(m);
    }

    public static Hush fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Entry> es = new ArrayList<>();
            if (m.get("entries") instanceof List<?> l) {
                for (Object o : l) {
                    if (!(o instanceof Map<?, ?> em) || !(em.get("kind") instanceof String k) || k.isEmpty()) continue;
                    String name = em.get("name") instanceof String s ? s : k;
                    int count = em.get("count") instanceof Number n ? Math.max(0, Math.min(CAP, n.intValue())) : 0;
                    if (es.stream().noneMatch(e -> e.kind().equals(k))) es.add(new Entry(k, name, count));
                }
            }
            Tune tune = Tune.DEFAULT;
            if (m.get("tune") instanceof Map<?, ?> t) {
                tune = new Tune(bool(t.get("allies"), true), bool(t.get("own"), true), bool(t.get("items"), true),
                        bool(t.get("returns"), true), t.get("next") instanceof String s ? s : "pull");
            }
            NullRules.Point last = m.get("last") instanceof String s ? NullRules.Point.of(s) : NullRules.Point.PUSH;
            return new Hush(es, tune, last);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static boolean bool(Object o, boolean fallback) {
        return o instanceof Boolean b ? b : fallback;
    }
}
