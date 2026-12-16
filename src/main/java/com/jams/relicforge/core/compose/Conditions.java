package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * What a rule's {@code "if"} can ask about the target, the caster and the world (rf203), beside the
 * caster-only checks {@link MotifRule} always had (chance, every, health_below, still_for, stacks).
 *
 * <p>Word conditions take one word or a list. A list holds if any plain word matches and no word
 * written with a leading {@code !} does: {@code "target": ["undead", "!boss"]} is "undead, but not a
 * boss"; {@code "target": "!player"} is "anything but a player". Different keys must all hold.
 *
 * <ul>
 *   <li>{@code target}: {@link #KINDS}, {@link #STATES}, {@link #TARGET_STATES}, an entity id
 *       ({@code minecraft:zombie}) or an entity tag ({@code #minecraft:skeletons})</li>
 *   <li>{@code target_health_below} / {@code target_health_above}: the target's health fraction</li>
 *   <li>{@code target_effect}: a status effect id (or list) the target carries</li>
 *   <li>{@code target_stacks}: at least this many of the relic's own stacks on the target</li>
 *   <li>{@code distance_below} / {@code distance_above}: blocks between caster and target</li>
 *   <li>{@code self}: {@link #STATES} of the caster; {@code self_effect}: an effect the caster carries</li>
 *   <li>{@code health_above}: the caster's health fraction (health_below was always there)</li>
 *   <li>{@code world}: {@link #WORLD} words, read where the caster stands</li>
 *   <li>{@code biome}: a biome id or {@code #tag} (or list); {@code dimension}: a dimension id (or list)</li>
 *   <li>{@code light_below} / {@code light_above}: light level 0..15 at the caster;
 *       {@code y_below} / {@code y_above}: the caster's height</li>
 *   <li>{@code resource_above} / {@code resource_below} (rf238): what the caster holds of data resources,
 *       {@code {"rage": 50}} (core.resource.ResourceRules); every one named must hold</li>
 *   <li>{@code foes_within} (rf261): a foe of the caster's (a monster, or anything hunting them) within this many
 *       blocks; allies, pets and peaceful animals don't count</li>
 *   <li>{@code depth_above} (strange side, RM10): how far down the caster is, in strata ({@link World#depth()})</li>
 *   <li>{@code crew_odd} (strange side, RM16): an odd number of the caster's Crew, the caster included, stand within
 *       this many blocks</li>
 * </ul>
 *
 * A rule that asks about the target only holds when there is one: the creature hit, killed or
 * stacked; for a cast, the creature being aimed at; for an artifact's struck rule, the attacker.
 */
public final class Conditions {
    private Conditions() {}

    /** What a creature is. */
    public static final Set<String> KINDS = Set.of("undead", "arthropod", "illager", "aquatic", "boss", "player", "animal",
            "monster", "golem", "villager", "flying", "ally", "baby", "large", "small");
    /** What a creature is doing or suffering; the caster can be asked these too. */
    public static final Set<String> STATES = Set.of("burning", "frozen", "wet", "in_water", "underwater", "in_lava", "airborne",
            "sneaking", "sprinting", "mounted", "gliding", "blocking", "full_health", "invisible", "glowing",
            "suited", "in_transit");
    /** States only a target has, measured against the caster. */
    public static final Set<String> TARGET_STATES = Set.of("behind", "unaware",
            // The Bloom's relics: not looking your way (Unseen), moved or made a noise in the last 3 s (Keen Ear).
            "unlooking", "heard");
    /** The world where the caster stands. */
    public static final Set<String> WORLD = Set.of("day", "dusk", "night", "dawn", "clear", "rain", "snow", "thunder",
            "full_moon", "new_moon", "open_sky", "underground", "plant");

    /** Strata (RM10): the depth of anywhere in the Backrooms, and the depth an Off-Plan floor's number is added to. */
    public static final double BACKROOMS_DEPTH = 4, OFF_PLAN_DEPTH = 6;

    /** Strata (RM10): the depth of an ordinary world height {@code y} (a stratum per 32 blocks under sea level). */
    public static double depthOf(double y) {
        return Math.max(0, (63 - y) / 32);
    }

    /** Every key an {@code "if"} may hold; anything else is a typo a datapack is told about. */
    public static final Set<String> KEYS = Set.of("chance", "every", "health_below", "health_above", "still_for", "stacks",
            "seconds", "cooldown", "target", "target_health_below", "target_health_above", "target_effect", "target_stacks",
            "distance_below", "distance_above", "self", "self_effect", "world", "biome", "dimension", "light_below",
            "light_above", "y_below", "y_above", "resource_above", "resource_below", "foes_within", "idle_for",
            "depth_above", "crew_odd");

    /** Keys that need a target to hold. */
    public static final Set<String> TARGET_KEYS = Set.of("target", "target_health_below", "target_health_above", "target_effect",
            "target_stacks", "distance_below", "distance_above");

    private static final Pattern ID = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** A creature a rule can ask about: the caster, or its target. */
    public interface Subject {
        /** Whether a word describes it: a kind, a state, its entity id, or {@code #tag} for an entity tag. */
        boolean is(String word);

        boolean hasEffect(String id);

        /** Health as a fraction of max (NaN when unknown). */
        double health();

        /** Blocks from the caster (0 for the caster itself, NaN when unknown). */
        double distance();

        /** The relic's own stacks on it. */
        int stacks();

        /** What it holds of the data resource {@code id} for the relic asking (rf238; NaN when it has none). */
        default double resource(String id) {
            return Double.NaN;
        }

        /** Nothing known: every question about it fails. */
        Subject UNKNOWN = new Subject() {
            public boolean is(String word) { return false; }
            public boolean hasEffect(String id) { return false; }
            public double health() { return Double.NaN; }
            public double distance() { return Double.NaN; }
            public int stacks() { return 0; }
        };
    }

    /** The world where the caster stands. */
    public interface World {
        /** One of {@link #WORLD}. */
        boolean is(String word);

        /** A biome id, or {@code #tag} for a biome tag. */
        boolean inBiome(String idOrTag);

        boolean inDimension(String id);

        /** Light level 0..15 (NaN when unknown). */
        double light();

        /** The caster's height (NaN when unknown). */
        double y();

        /** Whether a foe of the caster's is within {@code radius} blocks (rf261). */
        default boolean foesWithin(double radius) {
            return false;
        }

        /**
         * Strange side (RM10): how far down the caster is, in strata: under sea level a stratum per 32 blocks, anywhere in
         * the Backrooms {@link #BACKROOMS_DEPTH}, an Off-Plan floor {@link #OFF_PLAN_DEPTH} plus its number. NaN unknown.
         */
        default double depth() {
            return Double.NaN;
        }

        /** Strange side (RM16): how many of the caster's Crew, the caster included, are within {@code radius} blocks. */
        default int crewWithin(double radius) {
            return 1;
        }

        World UNKNOWN = new World() {
            public boolean is(String word) { return false; }
            public boolean inBiome(String idOrTag) { return false; }
            public boolean inDimension(String id) { return false; }
            public double light() { return Double.NaN; }
            public double y() { return Double.NaN; }
        };
    }

    /** Whether every target, caster and world condition of {@code c} holds. */
    static boolean hold(Map<String, Object> c, Subject self, Subject target, World world) {
        if (target == null && c.keySet().stream().anyMatch(TARGET_KEYS::contains)) return false;
        for (Map.Entry<String, Object> e : c.entrySet()) {
            Object v = e.getValue();
            boolean ok = switch (e.getKey()) {
                case "target" -> matches(v, target::is);
                case "target_health_below" -> target.health() < num(v);
                case "target_health_above" -> target.health() > num(v);
                case "target_effect" -> matches(v, target::hasEffect);
                case "target_stacks" -> target.stacks() >= num(v);
                case "distance_below" -> target.distance() < num(v);
                case "distance_above" -> target.distance() > num(v);
                case "self" -> matches(v, self::is);
                case "self_effect" -> matches(v, self::hasEffect);
                case "world" -> matches(v, world::is);
                case "biome" -> matches(v, world::inBiome);
                case "dimension" -> matches(v, world::inDimension);
                case "light_below" -> world.light() < num(v);
                case "light_above" -> world.light() > num(v);
                case "y_below" -> world.y() < num(v);
                case "y_above" -> world.y() > num(v);
                case "foes_within" -> world.foesWithin(num(v));
                case "depth_above" -> world.depth() > num(v);
                case "crew_odd" -> world.crewWithin(num(v)) % 2 == 1;
                case "resource_above" -> resources(v, self, true);
                case "resource_below" -> resources(v, self, false);
                default -> true; // the caster-only checks, done by MotifRule
            };
            if (!ok) return false;
        }
        return true;
    }

    /** Whether {@code self} holds more (or less) than each amount of {@code v}, a map of resource to amount. */
    private static boolean resources(Object v, Subject self, boolean above) {
        if (!(v instanceof Map<?, ?> m)) return false;
        for (Map.Entry<?, ?> e : m.entrySet()) {
            double held = self.resource(String.valueOf(e.getKey())), at = num(e.getValue());
            if (Double.isNaN(held) || (above ? held <= at : held >= at)) return false;
        }
        return true;
    }

    /** Any plain word holds and no {@code !word} does (no plain words: only the exclusions count). */
    public static boolean matches(Object v, Predicate<String> is) {
        boolean anyPlain = false, hit = false;
        for (String w : words(v)) {
            if (w.startsWith("!")) {
                if (is.test(w.substring(1))) return false;
            } else {
                anyPlain = true;
                if (!hit && is.test(w)) hit = true;
            }
        }
        return !anyPlain || hit;
    }

    /** One word or a list of words, lower case. */
    public static List<String> words(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) if (o != null) out.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
        } else if (v != null) {
            out.add(String.valueOf(v).trim().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** The plain words of a condition (exclusions left out). */
    public static List<String> plain(Object v) {
        return words(v).stream().filter(w -> !w.startsWith("!")).toList();
    }

    /** The excluded words of a condition, without their {@code !}. */
    public static List<String> excluded(Object v) {
        return words(v).stream().filter(w -> w.startsWith("!")).map(w -> w.substring(1)).toList();
    }

    private static double num(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        return Scaling.scaled(v) ? Scaling.value((Map<?, ?>) v, Scaling.Scale.BASE) : Double.NaN;
    }

    /** Why a rule's conditions can't be used (an unknown key or word, a word where a number goes), or null. */
    public static String problem(Map<String, Object> c) {
        for (Map.Entry<String, Object> e : c.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (!KEYS.contains(k)) return "unknown condition \"" + k + "\"";
            if (k.equals("resource_above") || k.equals("resource_below")) {
                String r = com.jams.relicforge.core.resource.ResourceRules.conditionProblem(k, v);
                if (r != null) return r;
                continue;
            }
            Set<String> allowed = switch (k) {
                case "target" -> union(KINDS, STATES, TARGET_STATES);
                case "self" -> STATES;
                case "world" -> WORLD;
                default -> null;
            };
            boolean idsAllowed = k.equals("target") || k.equals("biome") || k.equals("dimension") || k.endsWith("_effect");
            if (allowed != null || idsAllowed) {
                List<String> ws = words(v);
                if (ws.isEmpty()) return "\"" + k + "\" needs a word or a list of words";
                for (String w : ws) {
                    String bare = w.startsWith("!") ? w.substring(1) : w;
                    boolean known = allowed != null && allowed.contains(bare);
                    boolean id = idsAllowed && ID.matcher(bare).matches() && (bare.startsWith("#") ? !k.equals("dimension") && !k.endsWith("_effect") : true);
                    if (!known && !id) return "unknown word \"" + w + "\" for \"" + k + "\"";
                }
            } else if (Scaling.scaled(v)) {
                // rf261: a number that grows ({"base": 0.2, "per_tier": 0.05}), worked out where the rule is.
                String p = Scaling.problem(EffectSpec.of("if", k, v));
                if (p != null) return p;
            } else if (!(v instanceof Number)) {
                return "\"" + k + "\" needs a number";
            }
        }
        return null;
    }

    private static Set<String> union(Set<String> a, Set<String> b, Set<String> c) {
        Set<String> out = new LinkedHashSet<>(a);
        out.addAll(b);
        out.addAll(c);
        return out;
    }
}
