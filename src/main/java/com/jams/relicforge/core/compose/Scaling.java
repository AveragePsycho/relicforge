package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Numbers that grow (rf239): any number an effect takes (in a payload, a motif's rule, a boon, a trigger, nested in an
 * area) may be written as {@code {"base": 4, "per_tier": 1, "per_level": 0.05, "max": 8}} instead of a plain number,
 * the same words rites and data boons already use. It is worked out where it's used:
 * <pre>
 * base + per_tier x tier + per_level x (level - 1), then held between min and max
 * </pre>
 * tier is the relic's rarity counted from Common (0) to Mythic (4); a Transcendent relic reads its data numbers at Mythic's 4 (they are checked no further), its rise past Mythic is in its base damage and cost (core.cast.CastProfile) and its extra entries; level is its caster's level (a creature's comes from
 * the world's difficulty, its distance from spawn and whether it's an elite, rf261: core.bearer.BearerRules#casterLevel). Anything left unworked out (a check before a cast, say) reads as base. Every field but base is optional,
 * and a negative per_tier or per_level shrinks a number instead (a wait, a price).
 */
public final class Scaling {
    private Scaling() {}

    /** Where a relic stands: its rarity's tier and its caster's level. */
    public record Scale(int tier, int level) {
        /** Common, level 1: what an unscaled reading sees. */
        public static final Scale BASE = new Scale(0, 1);
    }

    public static final List<String> FIELDS = List.of("base", "per_tier", "per_level", "min", "max");
    /** The highest tier (Mythic) and level a scaled number is checked at, and so read at. */
    public static final int MAX_TIER = 4, MAX_LEVEL = 60;
    /** The far corners a scaled number is checked at: it must make sense at both. */
    public static final List<Scale> EXTREMES = List.of(Scale.BASE, new Scale(MAX_TIER, MAX_LEVEL), new Scale(MAX_TIER, 1), new Scale(0, MAX_LEVEL));

    /** Whether {@code v} is a scaled number. */
    public static boolean scaled(Object v) {
        return v instanceof Map<?, ?> m && m.containsKey("base");
    }

    /** A scaled number at {@code s}. */
    public static double value(Map<?, ?> m, Scale s) {
        double v = num(m, "base", 0) + num(m, "per_tier", 0) * Math.min(MAX_TIER, s.tier()) + num(m, "per_level", 0) * (Math.max(1, s.level()) - 1);
        if (m.get("min") instanceof Number lo) v = Math.max(lo.doubleValue(), v);
        if (m.get("max") instanceof Number hi) v = Math.min(hi.doubleValue(), v);
        return v;
    }

    /** {@code e} with every scaled number (its children's too) worked out at {@code s}; {@code e} itself if it has none. */
    public static EffectSpec resolve(EffectSpec e, Scale s) {
        if (!any(e)) return e;
        Map<String, Object> p = new LinkedHashMap<>();
        for (Map.Entry<String, Object> kv : e.params().entrySet()) {
            Object v = kv.getValue();
            if (kv.getKey().equals("effects")) p.put("effects", resolve(e.children(), s));
            else if (scaled(v)) p.put(kv.getKey(), value((Map<?, ?>) v, s));
            else p.put(kv.getKey(), v);
        }
        return new EffectSpec(e.type(), p);
    }

    public static List<EffectSpec> resolve(List<EffectSpec> effects, Scale s) {
        boolean anyScaled = false;
        for (EffectSpec e : effects) anyScaled |= any(e);
        if (!anyScaled) return effects;
        List<EffectSpec> out = new ArrayList<>(effects.size());
        for (EffectSpec e : effects) out.add(resolve(e, s));
        return out;
    }

    /** {@code r} with its actions' numbers, and (rf261) its conditions' numbers ("chance"), worked out at {@code s}. */
    public static MotifRule resolve(MotifRule r, Scale s) {
        List<EffectSpec> actions = resolve(r.actions(), s);
        Map<String, Object> conditions = resolveConditions(r.conditions(), s);
        return actions == r.actions() && conditions == r.conditions() ? r : new MotifRule(r.when(), conditions, actions, r.scope());
    }

    /** Conditions with every growing number worked out at {@code s}; {@code c} itself if none grows. */
    public static Map<String, Object> resolveConditions(Map<String, Object> c, Scale s) {
        if (c.values().stream().noneMatch(Scaling::scaled)) return c;
        Map<String, Object> out = new LinkedHashMap<>();
        c.forEach((k, v) -> out.put(k, scaled(v) ? (Object) value((Map<?, ?>) v, s) : v));
        return out;
    }

    public static List<MotifRule> resolveRules(List<MotifRule> rules, Scale s) {
        List<MotifRule> out = null;
        for (int i = 0; i < rules.size(); i++) {
            MotifRule r = resolve(rules.get(i), s);
            if (r != rules.get(i) && out == null) out = new ArrayList<>(rules.subList(0, i));
            if (out != null) out.add(r);
        }
        return out == null ? rules : out;
    }

    /** Whether {@code e} or anything nested in it has a scaled number. */
    public static boolean any(EffectSpec e) {
        for (Object v : e.params().values()) if (scaled(v)) return true;
        for (EffectSpec c : e.children()) if (any(c)) return true;
        return false;
    }

    /** The numbers of {@code e} (not its children) that grow or shrink with level, and by how much a level. */
    public static Map<String, Double> byLevel(EffectSpec e) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> kv : e.params().entrySet()) {
            if (scaled(kv.getValue()) && num((Map<?, ?>) kv.getValue(), "per_level", 0) != 0) {
                out.put(kv.getKey(), num((Map<?, ?>) kv.getValue(), "per_level", 0));
            }
        }
        return out;
    }

    /** The numbers of {@code e} (not its children) that grow or shrink with rank, and by how much a rank (rf253). */
    public static Map<String, Double> byTier(EffectSpec e) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> kv : e.params().entrySet()) {
            if (scaled(kv.getValue()) && num((Map<?, ?>) kv.getValue(), "per_tier", 0) != 0) {
                out.put(kv.getKey(), num((Map<?, ?>) kv.getValue(), "per_tier", 0));
            }
        }
        return out;
    }

    /** Why a scaled number in {@code e} (or nested in it) is malformed, or null. Its values are checked by resolving it. */
    public static String problem(EffectSpec e) {
        for (Map.Entry<String, Object> kv : e.params().entrySet()) {
            Object v = kv.getValue();
            if (!(v instanceof Map<?, ?> m) || kv.getKey().equals("effects")) continue;
            if (m.keySet().stream().noneMatch(k -> FIELDS.contains(String.valueOf(k)))) continue; // some other block, not a number
            if (!(m.get("base") instanceof Number)) return "\"" + kv.getKey() + "\" is a number or {\"base\": n, \"per_tier\": n, \"per_level\": n, \"min\": n, \"max\": n}";
            for (Map.Entry<?, ?> f : m.entrySet()) {
                String k = String.valueOf(f.getKey());
                if (!FIELDS.contains(k)) return "unknown field \"" + k + "\" in \"" + kv.getKey() + "\" (fields: " + FIELDS + ")";
                if (!(f.getValue() instanceof Number)) return "\"" + kv.getKey() + "." + k + "\" needs a number";
            }
            if (m.get("min") instanceof Number lo && m.get("max") instanceof Number hi && lo.doubleValue() > hi.doubleValue()) {
                return "\"" + kv.getKey() + "\" has its min above its max";
            }
        }
        for (EffectSpec c : e.children()) {
            String p = problem(c);
            if (p != null) return p;
        }
        return null;
    }

    private static double num(Map<?, ?> m, String k, double fallback) {
        return m.get(k) instanceof Number n ? n.doubleValue() : fallback;
    }
}
