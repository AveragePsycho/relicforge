package com.jams.relicforge.core.drop;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Relics, artifacts and shards in chests, other mods' included (rf364, Jams's answers all A). Read from
 * {@code data/<namespace>/relicforge_chest_loot/*.json}; files merge in load order like the bearers files.
 *
 * <pre>
 * {
 *   "default_tier": "default",
 *   "tiers": { "dungeon": { "rank": 2, "relic_chance": 0.04, "artifact_chance": 0.045, "shard_chance": 0.2,
 *                           "rarities": { "common": 40, "uncommon": 45, "rare": 15 },
 *                           "utility_chance": 0.06, "utility": ["key", "lantern"], "cinder_chance": 0.02 } },
 *   "rules": [ { "tier": "treasure", "match": ["minecraft:chests/ancient_city", "*:chests/*vault*"],
 *                "structures": ["minecraft:end_city", "#minecraft:on_treasure_maps"],
 *                "affinity": ["element:void"], "utility": ["key"], "utility_chance": 0.06, "priority": 10 } ],
 *   "keywords":   [ { "keywords": ["ocean", "shipwreck"], "affinity": ["element:water"] } ],
 *   "dimensions": { "minecraft:the_nether": 1, "minecraft:the_end": 2 },
 *   "climb_max_rank": 2
 * }
 * </pre>
 * A tier's {@code rank} orders the ladder a dimension climbs (steps up); a negative rank never climbs and drops nothing but
 * its rule's utility artifacts and blueprints ({@code exclude}). Blueprints ({@code blueprint_chance} on a tier or a
 * rule, which a rule's {@code blueprints} can hold to one artifact category) are rolled on their own like the utility
 * artifacts. Match patterns are loot table ids where {@code *} stands for anything;
 * the most specific matching rule wins (an exact id, then a structure, then the pattern with the most fixed letters, plus
 * the rule's {@code priority}), and a later rule wins a tie, so a datapack overrides the mod. Tables under {@code chests/} that no rule names take the
 * default tier; other tables only count when a rule names them. Mythic never comes from a chest, whatever a file says.
 * A dimension's climb stops at {@code climb_max_rank} (rf396: the Nether's +1 lifted every fortress and bastion chest to
 * treasure, so Fabled came early); a chest a rule already puts higher keeps its tier. Shards from a chest stop at Rare.
 * A tier's {@code cinder_chance} (rf486) is the odds of a Phoenix Cinder, rolled apart from everything else, and its
 * {@code sundry_chance} the odds of a sundry (design v2.1) at one of its rarities (Uncommon at most below rank 3, Rare at
 * most above), rolled apart the same way.
 */
public final class ChestLoot {

    public record Tier(String id, int rank, double relicChance, double artifactChance, double shardChance,
                       Map<Rarity, Integer> rarities, double utilityChance, List<String> utility, double cinderChance,
                       double blueprintChance, double sundryChance) {}

    public record Rule(String tier, List<String> match, List<String> structures, List<String> affinity,
                       List<String> utility, double utilityChance, int priority, double blueprintChance, String blueprints) {}

    public record Keyword(List<String> keywords, List<String> affinity) {}

    /** What a chest is: its tier after the dimension's climb, the rule that named it (null for the default), why. */
    public record Resolved(Tier tier, Rule rule, String reason, Set<String> affinity, List<String> utility, double utilityChance,
                           double blueprintChance, String blueprints) {}

    public enum Kind { RELIC, ARTIFACT, SHARD }

    public record Roll(Kind kind, Rarity rarity, int count) {}

    public static final double MAX_CHANCE = 0.9;

    private String defaultTier = "default";
    private int climbMaxRank = Integer.MAX_VALUE;
    private final Map<String, Tier> tiers = new LinkedHashMap<>();
    private final List<Rule> rules = new ArrayList<>();
    private final List<Keyword> keywords = new ArrayList<>();
    private final Map<String, Integer> dimensions = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();

    public Map<String, Tier> tiers() {
        return tiers;
    }

    public List<Rule> rules() {
        return rules;
    }

    public List<String> errors() {
        return errors;
    }

    public static ChestLoot load(List<Map.Entry<String, String>> files) {
        ChestLoot c = new ChestLoot();
        for (Map.Entry<String, String> f : files) {
            try {
                c.merge(Json.parseObject(f.getValue()));
            } catch (RuntimeException e) {
                c.errors.add(f.getKey() + ": " + e.getMessage());
            }
        }
        for (Rule r : c.rules) {
            if (!c.tiers.containsKey(r.tier())) c.errors.add("rule " + r.match() + r.structures() + " names unknown tier " + r.tier());
        }
        if (!c.tiers.containsKey(c.defaultTier)) c.errors.add("default tier " + c.defaultTier + " is not defined");
        return c;
    }

    /** Reads the whole file before changing anything, so a bad file leaves no half-merge behind. */
    @SuppressWarnings("unchecked")
    private void merge(Map<String, Object> o) {
        String def = o.containsKey("default_tier") ? string(o.get("default_tier"), "default_tier") : defaultTier;
        int climbMax = o.containsKey("climb_max_rank") ? (int) num(o, "climb_max_rank", climbMaxRank) : climbMaxRank;
        Map<String, Tier> newTiers = new LinkedHashMap<>();
        Object t = o.get("tiers");
        if (t != null) {
            if (!(t instanceof Map<?, ?> m)) throw new IllegalArgumentException("tiers needs an object");
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof Map<?, ?> tm)) throw new IllegalArgumentException("tier " + e.getKey() + " needs an object");
                String id = String.valueOf(e.getKey());
                newTiers.put(id, tier(id, (Map<String, Object>) tm, tiers.get(id)));
            }
        }
        List<Rule> newRules = new ArrayList<>();
        for (Map<String, Object> r : objects(o.get("rules"), "rules")) {
            List<String> match = r.containsKey("match") ? strings(r.get("match"), "match") : List.of();
            List<String> structures = r.containsKey("structures") ? strings(r.get("structures"), "structures") : List.of();
            if (match.isEmpty() && structures.isEmpty()) throw new IllegalArgumentException("a rule needs match or structures");
            for (String p : match) {
                if (p.indexOf(':') < 0) throw new IllegalArgumentException("match " + p + " needs a namespace (use *: for any)");
            }
            newRules.add(new Rule(string(r.get("tier"), "tier"), match, structures,
                    r.containsKey("affinity") ? strings(r.get("affinity"), "affinity") : List.of(),
                    r.containsKey("utility") ? strings(r.get("utility"), "utility") : null,
                    num(r, "utility_chance", -1), (int) num(r, "priority", 0), num(r, "blueprint_chance", -1),
                    r.containsKey("blueprints") ? string(r.get("blueprints"), "blueprints") : ""));
        }
        List<Keyword> newKeywords = new ArrayList<>();
        for (Map<String, Object> k : objects(o.get("keywords"), "keywords")) {
            newKeywords.add(new Keyword(strings(k.get("keywords"), "keywords").stream().map(s -> s.toLowerCase(Locale.ROOT)).toList(),
                    strings(k.get("affinity"), "affinity")));
        }
        Map<String, Integer> dims = new LinkedHashMap<>();
        Object d = o.get("dimensions");
        if (d != null) {
            if (!(d instanceof Map<?, ?> m)) throw new IllegalArgumentException("dimensions needs an object");
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof Number n)) throw new IllegalArgumentException("dimension " + e.getKey() + " needs a number");
                dims.put(String.valueOf(e.getKey()), n.intValue());
            }
        }

        if (Boolean.TRUE.equals(o.get("replace"))) {
            rules.clear();
            keywords.clear();
            dimensions.clear();
        }
        defaultTier = def;
        climbMaxRank = climbMax;
        tiers.putAll(newTiers);
        rules.addAll(newRules);
        keywords.addAll(newKeywords);
        dimensions.putAll(dims);
    }

    private static Tier tier(String id, Map<String, Object> o, Tier old) {
        Map<Rarity, Integer> rarities = old != null ? old.rarities() : Map.of(Rarity.COMMON, 1);
        Object r = o.get("rarities");
        if (r != null) {
            if (!(r instanceof Map<?, ?> m)) throw new IllegalArgumentException("rarities needs an object");
            Map<Rarity, Integer> out = new EnumMap<>(Rarity.class);
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof Number n)) throw new IllegalArgumentException("rarity " + e.getKey() + " needs a number");
                Rarity rarity = Rarity.byId(String.valueOf(e.getKey()));
                if (rarity == Rarity.MYTHIC) continue; // never from a chest
                out.put(rarity, Math.max(0, n.intValue()));
            }
            rarities = out;
        }
        return new Tier(id,
                (int) num(o, "rank", old != null ? old.rank() : 0),
                num(o, "relic_chance", old != null ? old.relicChance() : 0),
                num(o, "artifact_chance", old != null ? old.artifactChance() : 0),
                num(o, "shard_chance", old != null ? old.shardChance() : 0),
                rarities,
                num(o, "utility_chance", old != null ? old.utilityChance() : 0),
                o.containsKey("utility") ? strings(o.get("utility"), "utility") : old != null ? old.utility() : List.of(),
                num(o, "cinder_chance", old != null ? old.cinderChance() : 0),
                num(o, "blueprint_chance", old != null ? old.blueprintChance() : 0),
                num(o, "sundry_chance", old != null ? old.sundryChance() : 0));
    }

    // ---- Matching ----

    /** True for a loot table id pattern ({@code *} = anything) against an id. */
    public static boolean matches(String pattern, String id) {
        if (pattern.indexOf('*') < 0) return pattern.equals(id);
        String[] parts = pattern.split("\\*", -1);
        if (!id.startsWith(parts[0])) return false;
        int at = parts[0].length();
        for (int i = 1; i < parts.length - 1; i++) {
            int found = id.indexOf(parts[i], at);
            if (found < 0) return false;
            at = found + parts[i].length();
        }
        String last = parts[parts.length - 1];
        return id.length() - at >= last.length() && id.endsWith(last);
    }

    /** How specific a pattern is: an exact id beats any structure, which beats any wildcard pattern. */
    static int specificity(String pattern) {
        if (pattern.indexOf('*') < 0) return 10_000;
        return pattern.length() - (int) pattern.chars().filter(ch -> ch == '*').count();
    }

    /**
     * What this loot table is as a chest, or empty when Relicforge leaves it alone.
     *
     * @param table      the loot table id ("ns:path")
     * @param structures ids of the structures the chest stands in (may be empty)
     * @param inTag      whether one of those structures is in a structure tag ("ns:tag", no #)
     * @param dimension  the dimension id
     */
    public Optional<Resolved> resolve(String table, Collection<String> structures, Predicate<String> inTag, String dimension) {
        Rule best = null;
        int bestScore = -1;
        String reason = null;
        boolean byTable = false;
        for (Rule r : rules) {
            for (String p : r.match()) {
                if (!matches(p, table)) continue;
                int s = specificity(p) + r.priority();
                if (s >= bestScore) {
                    best = r;
                    bestScore = s;
                    reason = "table " + p;
                    byTable = true;
                }
            }
            for (String s : r.structures()) {
                boolean tag = s.startsWith("#");
                boolean hit = tag ? inTag.test(s.substring(1)) : structures.contains(s);
                if (!hit) continue;
                int score = (tag ? 4_000 : 5_000) + r.priority();
                if (score >= bestScore) {
                    best = r;
                    bestScore = score;
                    reason = "structure " + s;
                    byTable = false;
                }
            }
        }
        String path = table.substring(table.indexOf(':') + 1);
        // Audit 2026-10-25 (P1): only a chest's table counts unless a rule names it, so a modpack's loot bag or crate
        // opened in a village (a structure rule) or anywhere else (the default tier) isn't a renewable chest.
        boolean chest = path.startsWith("chests/") || path.contains("/chests/");
        if (best != null && !byTable && !chest) best = null;
        Tier tier;
        if (best != null) {
            tier = tiers.get(best.tier());
        } else {
            if (!chest) return Optional.empty();
            tier = tiers.get(defaultTier);
            reason = "default chest";
        }
        if (tier == null) return Optional.empty();
        int steps = dimensions.getOrDefault(dimension, 0);
        Tier climbed = climb(tier, steps);
        if (climbed != tier) reason += ", " + dimension + " +" + steps;

        Set<String> affinity = new TreeSet<>();
        if (best != null) affinity.addAll(best.affinity());
        StringBuilder words = new StringBuilder(path.toLowerCase(Locale.ROOT));
        for (String s : structures) words.append(' ').append(s.toLowerCase(Locale.ROOT));
        for (Keyword k : keywords) {
            for (String w : k.keywords()) {
                if (words.indexOf(w) >= 0) {
                    affinity.addAll(k.affinity());
                    break;
                }
            }
        }
        // Utility artifacts: the rule's own list and odds when it gives them, else the tier the chest started at.
        List<String> utility = best != null && best.utility() != null ? best.utility() : tier.utility();
        double utilityChance = best != null && best.utilityChance() >= 0 ? best.utilityChance() : tier.utilityChance();
        // Blueprints: the rule's odds when it gives them, else the tier the chest climbed to.
        double blueprintChance = best != null && best.blueprintChance() >= 0 ? best.blueprintChance() : climbed.blueprintChance();
        return Optional.of(new Resolved(climbed, best, reason, affinity, utility, utilityChance, blueprintChance,
                best != null ? best.blueprints() : ""));
    }

    /** Moves a tier up the ranked ladder, never past {@code climb_max_rank}; excluded tiers (negative rank) stay put. */
    Tier climb(Tier tier, int steps) {
        if (tier.rank() < 0 || steps <= 0 || tier.rank() >= climbMaxRank) return tier;
        List<Tier> ladder = tiers.values().stream().filter(t -> t.rank() >= 0 && t.rank() <= climbMaxRank)
                .sorted(java.util.Comparator.comparingInt(Tier::rank)).toList();
        int at = ladder.indexOf(tier);
        if (at < 0) return tier;
        return ladder.get(Math.min(ladder.size() - 1, at + steps));
    }

    // ---- Rolling ----

    /** At most one relic or artifact, else perhaps a shard. {@code multiplier} is the server's chest odds setting. */
    public static Optional<Roll> roll(Tier tier, SeededRandom rng, double multiplier) {
        if (tier.rank() < 0) return Optional.empty();
        double relic = Math.min(MAX_CHANCE, tier.relicChance() * multiplier);
        double artifact = Math.min(MAX_CHANCE - relic, tier.artifactChance() * multiplier);
        double x = rng.nextDouble();
        if (x < relic) return rarity(tier, rng).map(r -> new Roll(Kind.RELIC, r, 1));
        if (x < relic + artifact) return rarity(tier, rng).map(r -> new Roll(Kind.ARTIFACT, r, 1));
        if (rng.nextDouble() < Math.min(MAX_CHANCE, tier.shardChance() * multiplier)) {
            int count = rng.nextDouble() < 0.3 ? 2 : 1;
            return rarity(tier, rng).map(r -> new Roll(Kind.SHARD, DropTable.shardRank(r), count));
        }
        return Optional.empty();
    }

    /**
     * Whether this chest holds a Phoenix Cinder (rf486), rolled on its own; the tier's {@code cinder_chance}, scaled like
     * the rest but never above {@link #MAX_CINDER}.
     */
    public static boolean rollCinder(Tier tier, SeededRandom rng, double multiplier) {
        return tier.rank() >= 0 && tier.cinderChance() > 0 && rng.nextDouble() < Math.min(MAX_CINDER, tier.cinderChance() * multiplier);
    }

    /** A sundry in this chest (design v2.1): its rank (one of the tier's, Fabled and up never), or empty. */
    public static Optional<Rarity> rollSundry(Tier tier, SeededRandom rng, double multiplier) {
        if (tier.rank() < 0 || tier.sundryChance() <= 0 || rng.nextDouble() >= Math.min(MAX_CHANCE, tier.sundryChance() * multiplier)) {
            return Optional.empty();
        }
        // Ordinary chests stop at Uncommon (disposable); a treasure chest may hold a Rare one that keeps a use.
        Rarity top = tier.rank() >= 3 ? Rarity.RARE : Rarity.UNCOMMON;
        return rarity(tier, rng).map(r -> r.atLeast(top) ? top : r);
    }

    /** However the server scales chest odds, a cinder stays rare. */
    public static final double MAX_CINDER = 0.15;

    /** The utility artifact kinds this chest gives, each rolled on its own. */
    public static List<String> rollUtility(Resolved r, SeededRandom rng, double multiplier) {
        List<String> out = new ArrayList<>();
        double chance = Math.min(MAX_CHANCE, r.utilityChance() * multiplier);
        for (String kind : r.utility()) if (rng.nextDouble() < chance) out.add(kind);
        return out;
    }

    /** Whether this chest holds a blueprint. */
    public static boolean rollBlueprint(Resolved r, SeededRandom rng, double multiplier) {
        return r.blueprintChance() > 0 && rng.nextDouble() < Math.min(MAX_CHANCE, r.blueprintChance() * multiplier);
    }

    /** Relic forging rework (R3): a matrix pattern turns up where blueprints do, a little less often. */
    public static final double MATRIX_SHARE = 0.75;

    /** Whether this chest holds a matrix pattern (rolled on its own, after the blueprint). */
    public static boolean rollMatrixPattern(Resolved r, SeededRandom rng, double multiplier) {
        return r.blueprintChance() > 0 && rng.nextDouble() < Math.min(MAX_CHANCE, r.blueprintChance() * MATRIX_SHARE * multiplier);
    }

    static Optional<Rarity> rarity(Tier tier, SeededRandom rng) {
        List<Map.Entry<Rarity, Integer>> entries = tier.rarities().entrySet().stream()
                .filter(e -> e.getKey() != Rarity.MYTHIC).toList();
        Map.Entry<Rarity, Integer> e = rng.pickWeighted(entries, Map.Entry::getValue);
        return Optional.ofNullable(e).map(Map.Entry::getKey);
    }

    // ---- JSON helpers ----

    private static String string(Object v, String key) {
        if (!(v instanceof String s)) throw new IllegalArgumentException(key + " needs a string");
        return s;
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
