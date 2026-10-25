package com.jams.relicforge.core.ravenous;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Ravenous Edge has eaten and how it has grown (cornerstone 34, core.rite.RavenousRite), kept on its stack:
 * meals by {@link Diet}, the branches open (in the order they opened), the fused pair (Fabled up, "a+b"), the boss kind
 * its bane is named for, its final form (Mythic: the diet it ate most, fixed once reached) and its belly (polish P10:
 * meals stored since it last gorged, up to {@link #BELLY_MAX}, which the gorge press spends). Pure and immutable.
 */
public record Hunger(Map<String, Integer> eaten, List<String> open, String fusion, String bane, String form, int belly) {
    public static final Hunger EMPTY = new Hunger(Map.of(), List.of(), "", "", "", 0);
    public static final int MAX_LEVEL = 3;
    /** Meals the belly holds at most; a gorge needs {@link #GORGE_MEALS} of them. */
    public static final int BELLY_MAX = 30, GORGE_MEALS = 10;

    public Hunger(Map<String, Integer> eaten, List<String> open, String fusion, String bane, String form) {
        this(eaten, open, fusion, bane, form, 0);
    }

    public Hunger {
        Map<String, Integer> e = new LinkedHashMap<>();
        if (eaten != null) eaten.forEach((k, v) -> {
            if (Diet.byId(k) != null && v != null && v > 0) e.put(k, v);
        });
        eaten = Map.copyOf(e);
        List<String> o = new ArrayList<>();
        if (open != null) for (String s : open) if (Diet.byId(s) != null && !o.contains(s)) o.add(s);
        open = List.copyOf(o);
        fusion = fusion == null ? "" : fusion;
        bane = bane == null ? "" : bane;
        form = form == null ? "" : form;
        belly = Math.max(0, Math.min(BELLY_MAX, belly));
    }

    public int eaten(Diet d) {
        return eaten.getOrDefault(d.id(), 0);
    }

    public int total() {
        int n = 0;
        for (int v : eaten.values()) n += v;
        return n;
    }

    public boolean isOpen(Diet d) {
        return open.contains(d.id());
    }

    /**
     * The branch's level (0 closed): it opens with {@code feed} meals and grows at {@code feed * 3} and {@code feed * 8}.
     * Boss meals count twenty times over.
     */
    public int level(Diet d, int feed) {
        if (!isOpen(d)) return 0;
        int n = eaten(d) * (d == Diet.BOSS ? 20 : 1);
        int lv = 1;
        if (n >= feed * 3) lv = 2;
        if (n >= feed * 8) lv = 3;
        return lv;
    }

    /** Meals of {@code d} until its branch opens or grows, or 0 at its top. */
    public int toNext(Diet d, int feed) {
        int n = eaten(d) * (d == Diet.BOSS ? 20 : 1);
        int lv = level(d, feed);
        int need = lv == 0 ? feed : lv == 1 ? feed * 3 : lv == 2 ? feed * 8 : 0;
        if (need == 0) return 0;
        int per = d == Diet.BOSS ? 20 : 1;
        return Math.max(1, (int) Math.ceil((need - n) / (double) per));
    }

    /** The diet it ate most (ties to the first in {@link Diet} order), or null before its first meal. */
    public Diet favourite() {
        Diet best = null;
        int most = 0;
        for (Diet d : Diet.values()) {
            if (eaten(d) > most) {
                best = d;
                most = eaten(d);
            }
        }
        return best;
    }

    /**
     * It ate {@code meals} of {@code d}: the meals are counted, and the branch opens once it has {@code feed} (if fewer
     * than {@code maxBranches} are open). {@code boss} names a boss kind for a first boss meal.
     */
    public Hunger ate(Diet d, int meals, int feed, int maxBranches, String boss) {
        if (meals <= 0) return this;
        Map<String, Integer> e = new LinkedHashMap<>(eaten);
        e.merge(d.id(), meals, Integer::sum);
        List<String> o = new ArrayList<>(open);
        int n = e.get(d.id()) * (d == Diet.BOSS ? 20 : 1);
        if (!o.contains(d.id()) && n >= feed && o.size() < maxBranches) o.add(d.id());
        String b = bane.isEmpty() && d == Diet.BOSS && boss != null ? boss : bane;
        return new Hunger(e, o, fusion, b, form, belly + meals);
    }

    /** Branches that may fuse: open and at level 2 or more. */
    public List<Diet> fusible(int feed) {
        List<Diet> out = new ArrayList<>();
        for (String s : open) {
            Diet d = Diet.byId(s);
            if (d != null && level(d, feed) >= 2) out.add(d);
        }
        return out;
    }

    /** The two fused branches, or an empty list. */
    public List<Diet> fused() {
        int plus = fusion.indexOf('+');
        if (plus < 0) return List.of();
        Diet a = Diet.byId(fusion.substring(0, plus)), b = Diet.byId(fusion.substring(plus + 1));
        return a == null || b == null || a == b || !isOpen(a) || !isOpen(b) ? List.of() : List.of(a, b);
    }

    public Hunger fusing(String pair) {
        return new Hunger(eaten, open, pair == null ? "" : pair, bane, form, belly);
    }

    /** Its final form is fixed: named for what it ate most. */
    public Hunger formed() {
        Diet f = favourite();
        return form.isEmpty() && f != null ? new Hunger(eaten, open, fusion, bane, f.id(), belly) : this;
    }

    /** Whether it has stored enough to gorge (and has a branch to gorge with). */
    public boolean canGorge() {
        return belly >= GORGE_MEALS && !open.isEmpty();
    }

    /** It gorged: the belly is spent (what it has eaten, and so its branches, stays). */
    public Hunger gorged() {
        return belly == 0 ? this : new Hunger(eaten, open, fusion, bane, form, 0);
    }

    /**
     * How hard a gorge spending a belly of {@code meals} works, as a multiple of the branches' own strength on a hit:
     * {@link RavenousSpec#GORGE} at {@link #GORGE_MEALS}, up to twice that with a full belly.
     */
    public static double gorgePower(int meals) {
        double over = Math.max(0, Math.min(BELLY_MAX, meals) - GORGE_MEALS) / (double) (BELLY_MAX - GORGE_MEALS);
        return RavenousSpec.GORGE * (1 + over);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> e = new LinkedHashMap<>();
        eaten.forEach((k, v) -> e.put(k, (double) v));
        m.put("eaten", e);
        m.put("open", new ArrayList<Object>(open));
        m.put("fusion", fusion);
        m.put("bane", bane);
        m.put("form", form);
        m.put("belly", (double) belly);
        return Json.write(m);
    }

    public static Hunger fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Map<String, Integer> e = new LinkedHashMap<>();
            if (m.get("eaten") instanceof Map<?, ?> em) em.forEach((k, v) -> {
                if (v instanceof Number n) e.put(String.valueOf(k), n.intValue());
            });
            List<String> o = new ArrayList<>();
            if (m.get("open") instanceof List<?> l) for (Object x : l) o.add(String.valueOf(x));
            return new Hunger(e, o, str(m.get("fusion")), str(m.get("bane")), str(m.get("form")),
                    m.get("belly") instanceof Number n ? n.intValue() : 0);
        } catch (RuntimeException ex) {
            return EMPTY;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
