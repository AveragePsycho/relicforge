package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The remains a necromancy relic keeps, oldest first, plus the recipe its next thrall is raised from
 * (which remains is the body, and which parts are grafted on from others). Immutable: the item keeps
 * it as JSON and every change returns a new one.
 */
public record Ossuary(List<Remains> remains, ThrallRecipe recipe) {
    public static final Ossuary EMPTY = new Ossuary(List.of(), ThrallRecipe.NONE);

    public Ossuary {
        remains = List.copyOf(remains);
        recipe = recipe == null ? ThrallRecipe.NONE : recipe;
    }

    /**
     * Keeps {@code r}; when that would hold more than {@code capacity}, the oldest goes (and the recipe
     * forgets whatever pointed at it). With no room at all nothing is kept.
     */
    public Ossuary with(Remains r, int capacity) {
        if (capacity <= 0) return this;
        List<Remains> out = new ArrayList<>(remains);
        out.add(r);
        ThrallRecipe rec = recipe;
        while (out.size() > capacity) {
            out.remove(0);
            rec = rec.shifted();
        }
        return new Ossuary(out, rec);
    }

    public Ossuary withRecipe(ThrallRecipe r) {
        return new Ossuary(remains, r);
    }

    /** Spends nothing: raising from the ossuary never uses remains up (they're the relic's memory). */
    public boolean isEmpty() {
        return remains.isEmpty();
    }

    public String toJson() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (Remains r : remains) list.add(r.toMap());
        m.put("remains", list);
        if (!recipe.none()) m.put("recipe", recipe.toMap());
        return Json.write(m);
    }

    public static Ossuary fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Remains> rs = new ArrayList<>();
            if (m.get("remains") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> rm) rs.add(Remains.fromMap(rm));
            ThrallRecipe recipe = m.get("recipe") instanceof Map<?, ?> rm ? ThrallRecipe.fromMap(rm) : ThrallRecipe.NONE;
            return new Ossuary(rs, recipe.within(rs.size()));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
