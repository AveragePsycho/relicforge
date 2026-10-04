package com.jams.relicforge.core.bearer;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who carries relics, read from {@code data/<namespace>/relicforge_bearers/*.json}. Files merge in
 * load order: numbers in a later file replace earlier ones, lists add to them, and
 * {@code "replace": true} clears the lists first (to take over from the mod's defaults).
 *
 * <pre>
 * {
 *   "base_chance": 0.04,  "max_chance": 0.4,  "elite_chance": 0.1,
 *   "local_difficulty_weight": 1.0,
 *   "distance_step": 1000, "distance_bonus": 0.25, "max_distance_bonus": 2.0,
 *   "depth_bonus": 0.08,
 *   "drop_chance": 0.85, "extra_drop_chance": 0.35,
 *   "hostile_only": true,
 *   "spawn_reasons": ["natural", "structure", "patrol", "event", "reinforcement", "jockey", "chunk_generation", "mob_summoned"],
 *   "dimensions": { "minecraft:the_nether": 1.5 },
 *   "entities":   [ { "entities": ["#minecraft:raiders"], "multiplier": 1.5 } ],
 *   "affinities": [ { "entities": ["minecraft:blaze"], "affinity": ["element:fire", "bolt"] } ]
 * }
 * </pre>
 * Entity lists take ids or {@code #tags}. A multiplier of 0 means never.
 */
public final class BearerConfig {

    public record EntityRule(List<String> entities, double multiplier) {}

    public record AffinityRule(List<String> entities, List<String> affinity) {}

    public static final Set<String> DEFAULT_REASONS = Set.of("natural", "structure", "patrol", "event", "reinforcement",
            "jockey", "chunk_generation", "mob_summoned");

    private BearerRules.Settings settings = BearerRules.Settings.DEFAULT;
    private boolean hostileOnly = true;
    private Set<String> spawnReasons = DEFAULT_REASONS;
    private final Map<String, Double> dimensions = new LinkedHashMap<>();
    private final List<EntityRule> entities = new ArrayList<>();
    private final List<AffinityRule> affinities = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    public BearerRules.Settings settings() {
        return settings;
    }

    public boolean hostileOnly() {
        return hostileOnly;
    }

    public Set<String> spawnReasons() {
        return spawnReasons;
    }

    public Map<String, Double> dimensions() {
        return dimensions;
    }

    public List<EntityRule> entities() {
        return entities;
    }

    public List<AffinityRule> affinities() {
        return affinities;
    }

    public List<String> errors() {
        return errors;
    }

    /** Merges files given as (name, text) pairs, in order. Bad files are reported and skipped. */
    public static BearerConfig load(List<Map.Entry<String, String>> files) {
        BearerConfig c = new BearerConfig();
        for (Map.Entry<String, String> f : files) {
            try {
                c.merge(Json.parseObject(f.getValue()));
            } catch (RuntimeException e) {
                c.errors.add(f.getKey() + ": " + e.getMessage());
            }
        }
        return c;
    }

    /** Reads the whole file before changing anything, so a bad file leaves no half-merge behind. */
    private void merge(Map<String, Object> o) {
        BearerRules.Settings s = settings;
        BearerRules.Settings next = new BearerRules.Settings(
                num(o, "base_chance", s.baseChance()), num(o, "max_chance", s.maxChance()),
                num(o, "local_difficulty_weight", s.localWeight()), num(o, "distance_step", s.distanceStep()),
                num(o, "distance_bonus", s.distanceBonus()), num(o, "max_distance_bonus", s.maxDistanceBonus()),
                num(o, "depth_bonus", s.depthBonus()), num(o, "elite_chance", s.eliteChance()),
                num(o, "drop_chance", s.dropChance()), num(o, "extra_drop_chance", s.extraDropChance()));
        Object hostile = o.get("hostile_only");
        if (hostile != null && !(hostile instanceof Boolean)) throw new IllegalArgumentException("hostile_only needs true or false");
        Set<String> reasons = o.containsKey("spawn_reasons") ? Set.copyOf(strings(o.get("spawn_reasons"), "spawn_reasons")) : spawnReasons;
        Map<String, Double> dims = new LinkedHashMap<>();
        Object d = o.get("dimensions");
        if (d != null) {
            if (!(d instanceof Map<?, ?> m)) throw new IllegalArgumentException("dimensions needs an object");
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof Number n)) throw new IllegalArgumentException("dimension " + e.getKey() + " needs a number");
                dims.put(String.valueOf(e.getKey()), n.doubleValue());
            }
        }
        List<EntityRule> ents = new ArrayList<>();
        for (Map<String, Object> r : objects(o.get("entities"), "entities")) {
            ents.add(new EntityRule(strings(r.get("entities"), "entities"), num(r, "multiplier", 1)));
        }
        List<AffinityRule> affs = new ArrayList<>();
        for (Map<String, Object> r : objects(o.get("affinities"), "affinities")) {
            affs.add(new AffinityRule(strings(r.get("entities"), "entities"), strings(r.get("affinity"), "affinity")));
        }

        if (Boolean.TRUE.equals(o.get("replace"))) {
            dimensions.clear();
            entities.clear();
            affinities.clear();
        }
        settings = next;
        if (hostile instanceof Boolean b) hostileOnly = b;
        spawnReasons = reasons;
        dimensions.putAll(dims);
        entities.addAll(ents);
        affinities.addAll(affs);
    }

    /** The product of every entity rule that matches (ids and tags are matched by the caller). */
    public double entityMultiplier(java.util.function.Predicate<String> matches) {
        double m = 1;
        for (EntityRule r : entities) if (r.entities().stream().anyMatch(matches)) m *= r.multiplier();
        return m;
    }

    public Set<String> affinityOf(java.util.function.Predicate<String> matches) {
        Set<String> out = new java.util.TreeSet<>();
        for (AffinityRule r : affinities) if (r.entities().stream().anyMatch(matches)) out.addAll(r.affinity());
        return out;
    }

    private static double num(Map<String, Object> o, String key, double fallback) {
        Object v = o.get(key);
        if (v == null) return fallback;
        if (v instanceof Number n) return n.doubleValue();
        throw new IllegalArgumentException(key + " needs a number");
    }

    private static List<String> strings(Object v, String key) {
        if (!(v instanceof List<?> l)) throw new IllegalArgumentException(key + " needs a list of strings");
        List<String> out = new ArrayList<>();
        for (Object x : l) {
            if (!(x instanceof String s)) throw new IllegalArgumentException(key + " needs a list of strings");
            out.add(s);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Object v, String key) {
        if (v == null) return List.of();
        if (!(v instanceof List<?> l)) throw new IllegalArgumentException(key + " needs a list of objects");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object x : l) {
            if (!(x instanceof Map)) throw new IllegalArgumentException(key + " needs a list of objects");
            out.add((Map<String, Object>) x);
        }
        return out;
    }
}
