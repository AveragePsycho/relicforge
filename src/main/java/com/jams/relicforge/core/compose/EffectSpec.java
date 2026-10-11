package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One effect primitive and its parameters, as a datapack writes it:
 * {@code {"type": "mob_effect", "effect": "minecraft:slowness", "seconds": 4, "amplifier": 1}}.
 * Payloads are lists of these; motif rules use them as actions. The runtime behind each type is
 * cast.EffectPrimitives; the plain-language line for each is in core.explain.PowerExplainer.
 * See {@link Primitives} for every type and its parameters.
 */
public record EffectSpec(String type, Map<String, Object> params) {
    public EffectSpec {
        params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }

    public static EffectSpec of(String type, Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return new EffectSpec(type, m);
    }

    /** A number; a scaled one ({@link Scaling}) not yet worked out reads as its base, at Common and level 1. */
    public double num(String key, double fallback) {
        Object v = params.get(key);
        if (v instanceof Number n) return n.doubleValue();
        return Scaling.scaled(v) ? Scaling.value((Map<?, ?>) v, Scaling.Scale.BASE) : fallback;
    }

    public int integer(String key, int fallback) {
        return (int) Math.round(num(key, fallback));
    }

    public String str(String key, String fallback) {
        Object v = params.get(key);
        return v instanceof String s ? s : fallback;
    }

    /** Who it lands on: "target" (default), "self", "allies" (you and allies nearby) or "area". */
    public String target() {
        return str("target", "target");
    }

    /** Nested effects, for "area". */
    @SuppressWarnings("unchecked")
    public List<EffectSpec> children() {
        Object v = params.get("effects");
        if (!(v instanceof List<?> list)) return List.of();
        List<EffectSpec> out = new ArrayList<>();
        for (Object o : list) if (o instanceof EffectSpec e) out.add(e);
        return out;
    }
}
