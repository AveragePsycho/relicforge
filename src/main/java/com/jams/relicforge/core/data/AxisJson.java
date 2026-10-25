package com.jams.relicforge.core.data;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Axis entries to and from their datapack JSON. One file per entry, named by its id:
 * {@code data/<namespace>/relicforge/<axis>/<id>.json}. Example (a payload):
 * <pre>
 * {
 *   "weight": 5,
 *   "provides": ["control"],
 *   "excludes": ["self_only"],
 *   "effects": [{"type": "root", "seconds": 3}]
 * }
 * </pre>
 * and a motif:
 * <pre>
 * {
 *   "weight": 5,
 *   "words": ["of Harvests"],
 *   "rules": [{"when": "kill", "do": [{"type": "area", "radius": 3, "effects": [{"type": "damage", "share": 0.5}]}]}]
 * }
 * </pre>
 * Every field is optional; "disabled": true removes an entry another pack (or the mod) added.
 */
public final class AxisJson {
    private AxisJson() {}

    public static String folder(AxisType axis) {
        return axis.id();
    }

    public static AxisType axisOfFolder(String folder) {
        for (AxisType t : AxisType.values()) if (t.id().equals(folder)) return t;
        return null;
    }

    // --- reading ----------------------------------------------------------------------------

    public static AxisEntry read(AxisType axis, String id, Map<String, Object> j) {
        int weight = (int) Math.round(num(j, "weight", axis == AxisType.ELEMENT ? 10 : 5));
        Rarity min = Rarity.byId(str(j, "min_rarity", "common"));
        return new AxisEntry(id, axis, weight, min,
                strings(j, "provides"), strings(j, "requires_any"), strings(j, "excludes"),
                new ArrayList<>(strings(j, "words")),
                effects(j.get("effects")), rules(j.get("rules")), str(j, "description", ""),
                com.jams.relicforge.core.cast.ProjectileSpec.Tweak.read(j.get("projectile")),
                axis == AxisType.ELEMENT ? com.jams.relicforge.core.element.ElementSpec.read(j.get("element"))
                        : com.jams.relicforge.core.element.ElementSpec.NONE,
                tweaks(j.get("tweaks")),
                axis == AxisType.BOON ? com.jams.relicforge.core.role.Boons.readData(j.get("boon")) : null,
                axis == AxisType.RESOURCE ? com.jams.relicforge.core.resource.ResourceSpec.read(j.get("resource"))
                        : com.jams.relicforge.core.resource.ResourceSpec.NONE,
                axis == AxisType.DELIVERY ? com.jams.relicforge.core.cast.DeliverySpec.read(j.get("settings"))
                        : com.jams.relicforge.core.cast.DeliverySpec.NONE,
                axis == AxisType.TRIGGER ? com.jams.relicforge.core.role.TriggerSpec.read(j.get("settings"))
                        : com.jams.relicforge.core.role.TriggerSpec.NONE,
                axis == AxisType.FORM ? com.jams.relicforge.core.conjure.FormSpec.read(j.get("settings"))
                        : com.jams.relicforge.core.conjure.FormSpec.NONE,
                str(j, "origin", ""));
    }

    /** An entry's "tweaks": profile modifiers on its own relic (rf213). */
    @SuppressWarnings("unchecked")
    static List<com.jams.relicforge.core.compose.ProfileModifier> tweaks(Object v) {
        List<com.jams.relicforge.core.compose.ProfileModifier> out = new ArrayList<>();
        if (!(v instanceof List<?> list)) return out;
        for (Object o : list) if (o instanceof Map<?, ?> m) out.add(com.jams.relicforge.core.compose.ProfileModifier.read((Map<String, Object>) m));
        return out;
    }

    public static boolean disabled(Map<String, Object> j) {
        return Boolean.TRUE.equals(j.get("disabled"));
    }

    public static double order(Map<String, Object> j) {
        return num(j, "order", Double.MAX_VALUE);
    }

    @SuppressWarnings("unchecked")
    /** The JSON key an effect's own "type" param (a damage type) is written under. */
    public static final String DAMAGE_TYPE = "damage_type";

    public static List<EffectSpec> effects(Object v) {
        List<EffectSpec> out = new ArrayList<>();
        if (!(v instanceof List<?> list)) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            Map<String, Object> params = new LinkedHashMap<>();
            String type = "";
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                if (k.equals("type")) type = String.valueOf(e.getValue());
                // A damage effect's damage type is its "type" param, which would clash with the effect's own type in
                // JSON: there it's written "damage_type" (rf494; before, a written file lost the effect's type).
                else if (k.equals(DAMAGE_TYPE)) params.put("type", e.getValue());
                else if (k.equals("effects")) params.put(k, effects(e.getValue()));
                else params.put(k, e.getValue());
            }
            if (!type.isEmpty()) out.add(new EffectSpec(type, params));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static List<MotifRule> rules(Object v) {
        List<MotifRule> out = new ArrayList<>();
        if (!(v instanceof List<?> list)) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String when = String.valueOf(m.get("when") == null ? "cast" : m.get("when"));
            Map<String, Object> conds = m.get("if") instanceof Map<?, ?> c ? (Map<String, Object>) c : Map.of();
            out.add(new MotifRule(when, conds, effects(m.get("do")), com.jams.relicforge.core.compose.Scope.read(m.get("for"))));
        }
        return out;
    }

    // --- validation -------------------------------------------------------------------------

    private static final java.util.regex.Pattern STATE = java.util.regex.Pattern.compile("[a-z0-9_]+");
    private static final java.util.regex.Pattern ORIGIN = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_./-]+");

    /** Why an entry can't be used (a malformed status effect id, an unknown "when"), or null if it's fine. */
    public static String problem(AxisEntry e) {
        // rf279: provenance is a namespaced id, like relicforge:lobby.
        if (e.hasOrigin() && !ORIGIN.matcher(e.origin()).matches()) {
            return "bad \"origin\" \"" + e.origin() + "\" (a namespaced id like relicforge:lobby)";
        }
        for (EffectSpec raw : e.effects()) {
            // rf239: a number that grows is checked where it starts and where it ends up.
            String scaling = com.jams.relicforge.core.compose.Scaling.problem(raw);
            if (scaling != null) return scaling;
            for (com.jams.relicforge.core.compose.Scaling.Scale at : com.jams.relicforge.core.compose.Scaling.EXTREMES) {
                EffectSpec fx = com.jams.relicforge.core.compose.Scaling.resolve(raw, at);
                // rf236: input and step gates, and aim, are for a payload's own effects.
                String gate = com.jams.relicforge.core.cast.PressRules.problem(fx, e.axis() == AxisType.PAYLOAD);
                if (gate != null) return atScale(gate, raw, at);
                // rf238: spend is paid at the cast, so it's a payload's own effect too.
                String resource = com.jams.relicforge.core.resource.ResourceRules.problem(fx, e.axis() == AxisType.PAYLOAD);
                if (resource != null) return atScale(resource, raw, at);
                String p = problem(fx);
                if (p != null) return atScale(p, raw, at);
            }
        }
        if (!e.projectile().malformed().isEmpty()) return e.projectile().malformed().get(0) + " in \"projectile\"";
        if (!e.projectile().unknownFields().isEmpty()) {
            return "unknown \"projectile\" field(s) " + e.projectile().unknownFields() + " (fields: "
                    + com.jams.relicforge.core.cast.ProjectileSpec.fields() + ")";
        }
        Object look = e.projectile().set().get("look");
        if (look != null && com.jams.relicforge.core.cast.ProjectileSpec.Look.byId(String.valueOf(look), null) == null) {
            return "unknown projectile look \"" + look + "\"";
        }
        String element = com.jams.relicforge.core.element.ElementBook.problem(e.id(), e.element());
        if (element != null) return element;
        // rf255: an element's hit and rider are effects like any other.
        List<EffectSpec> own = new ArrayList<>(e.element().hit().effects());
        own.addAll(e.element().rider());
        for (EffectSpec fx : own) {
            String scaling = com.jams.relicforge.core.compose.Scaling.problem(fx);
            if (scaling != null) return scaling;
            String p = problem(fx);
            if (p != null) return "in the element's " + (e.element().rider().contains(fx) ? "rider" : "hit") + ": " + p;
        }
        for (com.jams.relicforge.core.compose.ProfileModifier t : e.tweaks()) {
            if (!com.jams.relicforge.core.compose.ProfileModifier.STATS.contains(t.stat())) {
                return "unknown tweak stat \"" + t.stat() + "\" (one of " + com.jams.relicforge.core.compose.ProfileModifier.STATS + ")";
            }
            if (t.multiply() < 0) return "a tweak's \"multiply\" can't be negative";
            if (t.add() == 0 && t.at(com.jams.relicforge.core.compose.Scaling.MAX_TIER).multiply() <= 0 && t.multiply() > 0) {
                return "a tweak's \"per_tier\" takes its \"multiply\" to nothing by Mythic";
            }
        }
        if (e.axis() == AxisType.BOON) {
            String boon = com.jams.relicforge.core.role.DataBoons.problem(e);
            if (boon != null) return boon;
        }
        // rf240: a delivery's shape and numbers as data.
        String settings = com.jams.relicforge.core.cast.DeliverySpec.problem(e.settings());
        if (settings != null) return settings;
        if (e.axis() == AxisType.DELIVERY) {
            String delivery = com.jams.relicforge.core.cast.DeliverySpec.problem(e);
            if (delivery != null) return delivery;
        }
        // rf241: what sets a trigger off, as data.
        String trigger = com.jams.relicforge.core.role.TriggerSpec.problem(e.id(), e.trigger());
        if (trigger != null) return trigger;
        // rf242: a form made like a built-in one, with its own numbers and trick.
        if (e.axis() == AxisType.FORM) {
            String form = com.jams.relicforge.core.conjure.FormSpec.problem(e);
            if (form != null) return form;
        }
        if (e.axis() == AxisType.TRIGGER && e.trigger().isEmpty() && com.jams.relicforge.core.role.Triggers.get(e.id()).isEmpty()) {
            return "a trigger the mod doesn't know by id needs a \"settings\" block saying what sets it off (\"on\": one of "
                    + com.jams.relicforge.core.role.Triggers.EVENTS + ")";
        }
        if (e.axis() == AxisType.RESOURCE) {
            String resource = com.jams.relicforge.core.resource.ResourceRules.problem(e.resource());
            if (resource != null) return resource;
        }
        if (e.axis() == com.jams.relicforge.core.axis.AxisType.PAYOFF) {
            long reached = e.rules().stream().filter(r -> r.when().equals("stacks_reached")).count();
            if (reached != 1 || e.rules().size() != 1) return "a payoff is exactly one rule, \"when\": \"stacks_reached\"";
        }
        for (MotifRule r : e.rules()) {
            String p = problem(r);
            if (p != null) return p;
            // rf243: a modifier's rules hear only what happens to its relic's casts (Jams: being struck, blocking and the rest
            // belong to reactive relics, whose trigger is what answers them).
            if (e.axis() == AxisType.MODIFIER && !com.jams.relicforge.core.compose.Primitives.LIVE_WHEN.contains(r.when())) {
                return "a " + e.axis().id() + "'s rules run on " + new java.util.TreeSet<>(com.jams.relicforge.core.compose.Primitives.LIVE_WHEN)
                        + ", not \"" + r.when() + "\" (a reactive relic's trigger answers that)";
            }
        }
        return null;
    }

    private static String problem(EffectSpec fx) {
        String cue = com.jams.relicforge.core.visual.ProcTheme.cueProblem(fx); // rf261
        if (cue != null) return cue;
        if (fx.type().equals("mob_effect") && !ID.matcher(fx.str("effect", "")).matches()) {
            return "bad status effect id \"" + fx.str("effect", "") + "\" (ids are lower case, like minecraft:slowness)";
        }
        String world = worldProblem(fx);
        if (world != null) return world;
        String damage = com.jams.relicforge.core.compose.DamageRules.problem(fx);
        if (damage != null) return damage;
        for (EffectSpec child : fx.children()) {
            String gate = com.jams.relicforge.core.cast.PressRules.problem(child, false);
            if (gate != null) return gate;
            String resource = com.jams.relicforge.core.resource.ResourceRules.problem(child, false);
            if (resource != null) return resource;
            String p = problem(child);
            if (p != null) return p;
        }
        return null;
    }

    /** The rf204 world primitives: ids that look like ids, shapes and words that exist. */
    private static String worldProblem(EffectSpec fx) {
        switch (fx.type()) {
            case "summon" -> {
                if (!ID.matcher(fx.str("entity", "")).matches()) return "summon needs an \"entity\" id, like minecraft:wolf";
                if (com.jams.relicforge.core.compose.Primitives.LEAVES_ITEMS.contains(fx.str("entity", ""))) {
                    return "summon can't bring " + fx.str("entity", "") + " (it would leave real items behind)";
                }
            }
            case "set_block" -> {
                String block = fx.str("block", "element");
                if (!block.equals("element") && !block.equals("crystal") && !ID.matcher(block).matches()) {
                    return "set_block's \"block\" is \"element\", \"crystal\" or a block id, not \"" + block + "\"";
                }
                String shape = fx.str("shape", "spot");
                if (!com.jams.relicforge.core.compose.BlockShapes.SHAPES.contains(shape)) return "unknown set_block shape \"" + shape + "\"";
                // rf279: a lent block's properties, like {"damp": 2}: names and values as a block state writes them.
                Object state = fx.params().get("state");
                if (state != null) {
                    if (!(state instanceof Map<?, ?> props)) return "set_block's \"state\" is a block's properties, like {\"damp\": 2}";
                    if (block.equals("element") || block.equals("crystal")) return "set_block's \"state\" is for a block id, not \"" + block + "\"";
                    for (Map.Entry<?, ?> p : props.entrySet()) {
                        String v = p.getValue() instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
                                ? String.valueOf(n.longValue()) : String.valueOf(p.getValue());
                        if (!STATE.matcher(String.valueOf(p.getKey())).matches() || !STATE.matcher(v).matches()) {
                            return "set_block's \"state\" has \"" + p.getKey() + "\": " + p.getValue() + " (lower-case names and values, like \"damp\": 2)";
                        }
                    }
                }
                for (String w : com.jams.relicforge.core.compose.Conditions.words(fx.params().get("replace"))) {
                    String bare = w.startsWith("#") ? w.substring(1) : w;
                    if (!com.jams.relicforge.core.compose.Primitives.REPLACE_WORDS.contains(w) && !ID.matcher(bare).matches()) {
                        return "set_block can't replace \"" + w + "\" (air, water, lava, fluid, ground, or block ids and #tags)";
                    }
                }
            }
            case "attribute" -> {
                if (!ID.matcher(fx.str("attribute", "")).matches()) return "attribute needs an \"attribute\" id, like minecraft:generic.armor";
                if (!com.jams.relicforge.core.compose.Primitives.ATTRIBUTE_OPERATIONS.contains(fx.str("operation", "add"))) {
                    return "attribute's \"operation\" is add, multiply or multiply_total";
                }
            }
            case "teleport" -> {
                if (!com.jams.relicforge.core.compose.Primitives.TELEPORT_TO.contains(fx.str("to", "point"))) {
                    return "teleport's \"to\" is point, target, behind or unseen";
                }
            }
            case "mend", "undying", "revive" -> {
                String mend = com.jams.relicforge.core.compose.MendRules.problem(fx);
                if (mend != null) return mend;
            }
            case "reveal", "scry", "decoy", "images" -> {
                String senses = com.jams.relicforge.core.compose.IllusionRules.problem(fx);
                if (senses != null) return senses;
            }
            case "taunt", "pacify", "tame", "shape", "borrow" -> {
                String mobs = com.jams.relicforge.core.compose.MobRules.problem(fx);
                if (mobs != null) return mobs;
            }
            case "steal", "transmute", "enchant", "repair", "give" -> {
                String items = com.jams.relicforge.core.compose.ItemRules.problem(fx);
                if (items != null) return items;
            }
            case "weather", "time" -> {
                String sky = com.jams.relicforge.core.compose.SkyRules.problem(fx);
                if (sky != null) return sky;
            }
            default -> {}
        }
        return null;
    }

    // --- writing ----------------------------------------------------------------------------

    public static Map<String, Object> write(AxisEntry e, int order) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("order", order);
        j.put("weight", e.weight());
        if (e.minRarity() != Rarity.COMMON) j.put("min_rarity", e.minRarity().id());
        if (!e.provides().isEmpty()) j.put("provides", sorted(e.provides()));
        if (!e.requiresAny().isEmpty()) j.put("requires_any", sorted(e.requiresAny()));
        if (!e.excludes().isEmpty()) j.put("excludes", sorted(e.excludes()));
        if (!e.words().isEmpty()) j.put("words", e.words());
        if (!e.effects().isEmpty()) j.put("effects", writeEffects(e.effects()));
        if (!e.rules().isEmpty()) j.put("rules", writeRules(e.rules()));
        if (!e.description().isEmpty()) j.put("description", e.description());
        if (!e.projectile().isEmpty()) j.put("projectile", e.projectile().write());
        if (!e.element().isEmpty()) j.put("element", e.element().write());
        if (!e.tweaks().isEmpty()) {
            List<Object> tw = new ArrayList<>();
            for (com.jams.relicforge.core.compose.ProfileModifier t : e.tweaks()) tw.add(t.write());
            j.put("tweaks", tw);
        }
        if (e.boon() != null) j.put("boon", com.jams.relicforge.core.role.Boons.writeData(e.boon()));
        if (!e.resource().isEmpty()) j.put("resource", e.resource().write());
        if (!e.settings().isEmpty()) j.put("settings", e.settings().write());
        if (!e.trigger().isEmpty()) j.put("settings", e.trigger().write());
        if (!e.conjure().isEmpty()) j.put("settings", e.conjure().write());
        if (e.hasOrigin()) j.put("origin", e.origin());
        return j;
    }

    /** Rules as datapack JSON (artifact affixes and sets write theirs the same way). */
    public static List<Object> writeRules(List<MotifRule> rules) {
        List<Object> out = new ArrayList<>();
        for (MotifRule r : rules) {
            Map<String, Object> rj = new LinkedHashMap<>();
            rj.put("when", r.when());
            if (!r.conditions().isEmpty()) rj.put("if", r.conditions());
            rj.put("do", writeEffects(r.actions()));
            if (!r.scope().isAll()) rj.put("for", r.scope().write());
            out.add(rj);
        }
        return out;
    }

    /** Rules from datapack JSON, as a motif writes them. */
    public static List<MotifRule> readRules(Object v) {
        return rules(v);
    }

    /** Why a rule can't be used (unknown "when", malformed status effect), or null. */
    public static String problem(MotifRule r) {
        if (!com.jams.relicforge.core.compose.Primitives.WHEN.contains(r.when())) return "unknown \"when\": " + r.when();
        String c = com.jams.relicforge.core.compose.Conditions.problem(r.conditions());
        if (c != null) return c;
        for (EffectSpec raw : r.actions()) {
            String scaling = com.jams.relicforge.core.compose.Scaling.problem(raw);
            if (scaling != null) return scaling;
            for (com.jams.relicforge.core.compose.Scaling.Scale at : com.jams.relicforge.core.compose.Scaling.EXTREMES) {
                EffectSpec fx = com.jams.relicforge.core.compose.Scaling.resolve(raw, at);
                String gate = com.jams.relicforge.core.cast.PressRules.problem(fx, false);
                if (gate != null) return atScale(gate, raw, at);
                String resource = com.jams.relicforge.core.resource.ResourceRules.problem(fx, false);
                if (resource != null) return atScale(resource, raw, at);
                String p = problem(fx);
                if (p != null) return atScale(p, raw, at);
            }
        }
        return null;
    }

    /** A problem found with a scaled number worked out at {@code at}: says where, so a pack author can find it. */
    private static String atScale(String problem, EffectSpec raw, com.jams.relicforge.core.compose.Scaling.Scale at) {
        if (!com.jams.relicforge.core.compose.Scaling.any(raw)) return problem;
        return problem + " (at tier " + at.tier() + ", level " + at.level() + ")";
    }

    public static List<Object> writeEffects(List<EffectSpec> effects) {
        List<Object> out = new ArrayList<>();
        for (EffectSpec e : effects) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", e.type());
            for (Map.Entry<String, Object> p : e.params().entrySet()) {
                if (p.getKey().equals("effects")) m.put("effects", writeEffects(e.children()));
                else if (p.getKey().equals("type")) m.put(DAMAGE_TYPE, p.getValue());
                else m.put(p.getKey(), p.getValue());
            }
            out.add(m);
        }
        return out;
    }

    // --- helpers ----------------------------------------------------------------------------

    private static List<String> sorted(Set<String> s) {
        List<String> l = new ArrayList<>(s);
        l.sort(String::compareTo);
        return l;
    }

    static double num(Map<String, Object> j, String k, double fallback) {
        return j.get(k) instanceof Number n ? n.doubleValue() : fallback;
    }

    static String str(Map<String, Object> j, String k, String fallback) {
        return j.get(k) instanceof String s ? s : fallback;
    }

    static Set<String> strings(Map<String, Object> j, String k) {
        Set<String> out = new LinkedHashSet<>();
        if (j.get(k) instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }
}
