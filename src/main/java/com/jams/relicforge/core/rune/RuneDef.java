package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One rune (rf85), from {@code data/<ns>/relicforge/rune/<id>.json}:
 * <pre>
 * { "clause": "when", "type": "ward", "shape": "aqaa",
 *   "family": "",            // an awl affix family it needs ("" for none): lapidary, wright, verdant, ...
 *   "tier": 0,               // the awl material tier it needs (0 wood ... 4 netherite)
 *   "requires_any": [],      // tags the focus relic needs one of ("projectile", "element:earth", ...)
 *   "params": {"radius": 3} }   // over the type's defaults (core.rune.RuneTypes)
 * </pre>
 * {@code shape} is its turns (core.rune.Stroke) from either end; no two runes may share one.
 */
public record RuneDef(String id, Clause clause, String type, String shape, String family, int tier, List<String> requiresAny,
                      Map<String, Object> params) {
    public RuneDef {
        shape = Stroke.canonical(shape);
        requiresAny = List.copyOf(requiresAny);
        params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }

    public RuneTypes.Type kind() {
        return RuneTypes.get(clause, type);
    }

    /** A parameter: this rune's own, else its type's default. */
    public double num(String key, double fallback) {
        Object v = params.get(key);
        if (v instanceof Number n) return n.doubleValue();
        Object d = kind() == null ? null : kind().defaults().get(key);
        return d instanceof Number n ? n.doubleValue() : fallback;
    }

    /** Reads one from its JSON. Throws IllegalArgumentException naming what's wrong. */
    @SuppressWarnings("unchecked")
    public static RuneDef read(String id, Map<String, Object> m) {
        Clause clause = Clause.byId(String.valueOf(m.get("clause")));
        if (clause == null) throw new IllegalArgumentException(id + ": unknown clause " + m.get("clause"));
        String type = String.valueOf(m.getOrDefault("type", id));
        if (RuneTypes.get(clause, type) == null) throw new IllegalArgumentException(id + ": no " + clause.id() + " type " + type);
        String shape = String.valueOf(m.get("shape"));
        if (shape.length() < 1 || !shape.matches("[wqade]+")) throw new IllegalArgumentException(id + ": bad shape " + shape);
        String problem = Stroke.draw(shape, new Hex(0, 0), 0).problem();
        if (problem != null) throw new IllegalArgumentException(id + ": shape " + shape + " is " + problem);
        List<String> req = new ArrayList<>();
        if (m.get("requires_any") instanceof List<?> l) for (Object o : l) req.add(String.valueOf(o));
        Map<String, Object> params = m.get("params") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
        int tier = m.get("tier") instanceof Number n ? n.intValue() : 0;
        return new RuneDef(id, clause, type, shape, String.valueOf(m.getOrDefault("family", "")), tier, req, params);
    }
}
