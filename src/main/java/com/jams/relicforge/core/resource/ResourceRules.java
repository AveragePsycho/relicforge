package com.jams.relicforge.core.resource;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resources written as data (rf238; runtime in cast.Resources), beside Mana and Stamina. A resource is an entry in
 * the {@code resource} folder ({@link ResourceSpec}); relics use it through two effects and two conditions:
 * <ul>
 *   <li>{@code spend} [resource, amount, all, power_per]: the cast costs amount of it, on top of the relic's own
 *   cost; without enough the relic doesn't go off. With all, the cast takes everything there is (at least amount)
 *   and each point taken makes it power_per stronger, up to {@link #MAX_POWER} times. A payload's own effect, so it
 *   takes the input and step gates: a hold that spends where the tap doesn't.</li>
 *   <li>{@code gain} [resource, amount]: the caster gains amount. Wherever an effect goes: once a cast on "self", for
 *   each creature hit on "target", in a motif's rule ("when": "kill").</li>
 *   <li>Conditions {@code resource_above} / {@code resource_below}: {"rage": 50}, what the caster holds.</li>
 * </ul>
 * A resource counts for a player while a relic in their core uses it: only then does it regen, gain from what they
 * do and show. One that overheats locks every relic that uses it until it has vented.
 */
public final class ResourceRules {
    private ResourceRules() {}

    /** What a resource's own gains answer to. */
    public static final List<String> EVENT_ORDER = List.of("hit", "kill", "struck", "cast");
    public static final Set<String> EVENTS = Set.copyOf(EVENT_ORDER);
    public static final double MAX_MAX = 1000, MAX_OVERHEAT = 30, MAX_DELAY = 60;
    /** Most a "spend all" makes a cast stronger: three times. */
    public static final double MAX_POWER = 3;
    /** A resource of whole points no more than this shows as pips. */
    public static final int MAX_PIPS = 10;
    /** Most per-relic pools a player keeps for relics no longer in their core. */
    public static final int MAX_LOOSE_POOLS = 32;
    public static final String SPEND = "spend", GAIN = "gain";
    public static final String ABOVE = "resource_above", BELOW = "resource_below";

    /** Where {@code id}'s amount for the relic {@code seed} is kept: per relic, or one for all. */
    public static String key(String id, ResourceSpec spec, long seed) {
        return spec.perRelic() ? id + "#" + Long.toHexString(seed) : id;
    }

    /** Whether the HUD shows the pool {@code key} while the relic {@code selectedSeed} is picked: shared ones always, a relic's own only for it. */
    public static boolean shown(String key, long selectedSeed, boolean anySelected) {
        int hash = key.indexOf('#');
        return hash < 0 || anySelected && key.substring(hash + 1).equals(Long.toHexString(selectedSeed));
    }

    /** The resource id a pool key is for. */
    public static String idOf(String key) {
        int hash = key.indexOf('#');
        return hash < 0 ? key : key.substring(0, hash);
    }

    /** How much stronger a cast is for {@code spent} at {@code powerPer} a point. */
    public static double power(double spent, double powerPer) {
        return Math.min(MAX_POWER, 1 + Math.max(0, spent) * Math.max(0, powerPer));
    }

    /** What a spend effect takes from {@code held}: amount, or for "all" everything held (if at least amount); -1 if it can't be paid. */
    public static double cost(EffectSpec spend, double held) {
        double amount = spend.num("amount", 1);
        if (held + 1e-9 < amount) return -1;
        return all(spend) ? held : amount;
    }

    /** Whether a spend takes everything there is. */
    public static boolean all(EffectSpec spend) {
        return Boolean.TRUE.equals(spend.params().get("all"));
    }

    /** The resources (by id) a relic's entries name in their effects, rules and conditions, in order. */
    public static Set<String> uses(RelicGenome g, AxisPool pool) {
        Set<String> out = new LinkedHashSet<>();
        for (AxisEntry e : entries(g, pool)) named(e, out);
        // The Exosuit runs on heat (core.exo.ExoRules): its relic shows the heat bar and is locked while it vents.
        if (g.signature().rite().kind().equals(com.jams.relicforge.core.rite.ExosuitRite.ID)) out.add(com.jams.relicforge.core.exo.ExoRules.HEAT);
        return out;
    }

    /** The resources {@code e} names in its effects, its rules and their conditions, and its trigger's "if". */
    public static Set<String> named(AxisEntry e) {
        Set<String> out = new LinkedHashSet<>();
        named(e, out);
        return out;
    }

    private static void named(AxisEntry e, Set<String> out) {
        collect(e.effects(), out);
        for (MotifRule r : e.rules()) {
            collect(r.actions(), out);
            conditionResources(r.conditions(), out);
        }
        conditionResources(e.trigger().conditions(), out); // rf246: a trigger can ask resource_above too
    }

    /**
     * rf259: a payload that spends or gains a resource stays off reactive relics, which fire by themselves without paying
     * one (role.ReactiveService), so a spend would be free there. (Bearers keep none either: core.bearer.BearerRules.forPlayers.)
     */
    public static Set<String> excludes(List<EffectSpec> effects, Set<String> excludes) {
        Set<String> named = new LinkedHashSet<>();
        collect(effects, named);
        if (named.isEmpty()) return excludes;
        Set<String> out = new LinkedHashSet<>(excludes);
        out.add(com.jams.relicforge.core.role.Roles.tag(com.jams.relicforge.core.role.Roles.REACTIVE));
        return out;
    }

    /** A relic's own spend effects (its payloads'), in order. */
    public static List<EffectSpec> spends(List<EffectSpec> payloadEffects) {
        List<EffectSpec> out = new ArrayList<>();
        for (EffectSpec e : payloadEffects) if (e.type().equals(SPEND)) out.add(e);
        return out;
    }

    private static void collect(List<EffectSpec> effects, Set<String> out) {
        for (EffectSpec e : effects) {
            if (e.type().equals(SPEND) || e.type().equals(GAIN)) out.add(e.str("resource", ""));
            collect(e.children(), out);
        }
    }

    private static void conditionResources(Map<String, Object> c, Set<String> out) {
        for (String k : List.of(ABOVE, BELOW)) {
            if (c.get(k) instanceof Map<?, ?> m) for (Object id : m.keySet()) out.add(String.valueOf(id));
        }
    }

    /** Every entry a relic is made of that can carry effects or rules. */
    static List<AxisEntry> entries(RelicGenome g, AxisPool pool) {
        List<AxisEntry> out = new ArrayList<>();
        add(out, pool, AxisType.DELIVERY, g.delivery());
        if (g.hasForm()) add(out, pool, AxisType.FORM, g.form());
        for (String p : g.payloads()) add(out, pool, AxisType.PAYLOAD, p);
        for (String m : g.activeMotifs()) add(out, pool, AxisType.MOTIF, m);
        for (String m : g.activeModifiers()) add(out, pool, AxisType.MODIFIER, m);
        if (!g.boon().isEmpty()) add(out, pool, AxisType.BOON, g.boon());
        if (!g.trigger().isEmpty()) add(out, pool, AxisType.TRIGGER, g.trigger());
        return out;
    }

    private static void add(List<AxisEntry> out, AxisPool pool, AxisType axis, String id) {
        if (id == null || id.isEmpty()) return;
        pool.get(axis, id).ifPresent(out::add);
    }

    // --- validation -------------------------------------------------------------------------

    /** Why a resource entry's block can't be used, or null. */
    public static String problem(ResourceSpec s) {
        if (s.isEmpty()) return "a resource needs a \"resource\" block";
        if (!s.unknown().isEmpty()) return "unknown \"resource\" field(s) " + s.unknown() + " (fields: " + ResourceSpec.FIELDS + ")";
        if (s.max() < 1 || s.max() > MAX_MAX) return "a resource's \"max\" is 1 to " + (int) MAX_MAX;
        if (s.start() < 0 || s.start() > s.max()) return "a resource's \"start\" is 0 to its max";
        if (Math.abs(s.regen()) > s.max()) return "a resource's \"regen\" (a second) can't be more than its max either way";
        if (s.delay() < 0 || s.delay() > MAX_DELAY) return "a resource's \"delay\" is 0 to " + (int) MAX_DELAY + " seconds";
        if (s.overheat() < 0 || s.overheat() > MAX_OVERHEAT) return "a resource's \"overheat\" is 0 to " + (int) MAX_OVERHEAT + " seconds";
        for (Map.Entry<String, Double> g : s.gains().entrySet()) {
            if (g.getValue() <= 0 || g.getValue() > s.max()) return "a resource's gain on " + g.getKey() + " is above 0 and at most its max";
        }
        return null;
    }

    /**
     * Why {@code e} can't be used with the resources the pool has, or null (rf246): every resource it names must be
     * an entry in the resource folder (a misspelt one would make the relic free), and a spend must fit in the
     * resource's max at every rarity and level (more could never be paid).
     */
    public static String poolProblem(AxisEntry e, Map<String, ResourceSpec> resources) {
        for (String id : named(e)) {
            if (!resources.containsKey(id)) {
                return "no resource entry has the id \"" + id + "\"" + (resources.isEmpty() ? "" : " (resources: " + new java.util.TreeSet<>(resources.keySet()) + ")");
            }
        }
        List<EffectSpec> spends = new ArrayList<>();
        for (EffectSpec raw : e.effects()) if (raw.type().equals(SPEND)) spends.add(raw);
        for (EffectSpec raw : spends) {
            ResourceSpec spec = resources.get(raw.str("resource", ""));
            for (com.jams.relicforge.core.compose.Scaling.Scale at : com.jams.relicforge.core.compose.Scaling.EXTREMES) {
                double amount = com.jams.relicforge.core.compose.Scaling.resolve(raw, at).num("amount", 1);
                if (amount > spec.max() + 1e-9) {
                    return "spend takes " + fmt(amount) + " " + raw.str("resource", "") + ", more than its max of " + fmt(spec.max())
                            + (com.jams.relicforge.core.compose.Scaling.any(raw) ? " (at tier " + at.tier() + ", level " + at.level() + ")" : "")
                            + ", so it could never be paid";
                }
            }
        }
        return null;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** Why a spend or gain effect can't be used, or null. {@code top} is whether it's a payload's own effect. */
    public static String problem(EffectSpec e, boolean top) {
        if (!e.type().equals(SPEND) && !e.type().equals(GAIN)) return null;
        if (e.str("resource", "").isEmpty()) return e.type() + " needs a \"resource\" (the id of an entry in the resource folder)";
        double amount = e.num("amount", 1);
        if (amount <= 0 || amount > MAX_MAX) return e.type() + "'s \"amount\" is above 0 and at most " + (int) MAX_MAX;
        if (e.type().equals(GAIN) && (e.target().equals("allies") || e.target().equals("area"))) {
            return "gain always goes to the caster: \"self\" for once a cast, \"target\" for each creature hit";
        }
        if (e.type().equals(SPEND)) {
            if (!top) return "spend is paid as the cast goes off, so it's a payload's own effect";
            if (e.num("power_per", 0) < 0) return "spend's \"power_per\" can't be negative";
            if (e.params().containsKey("power_per") && !all(e)) return "spend's \"power_per\" goes with \"all\": true";
        }
        return null;
    }

    /** Why a resource condition can't be used, or null: {"rage": 50}. */
    public static String conditionProblem(String key, Object v) {
        if (!(v instanceof Map<?, ?> m) || m.isEmpty()) return "\"" + key + "\" is resources and amounts: {\"rage\": 50}";
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (!(e.getValue() instanceof Number)) return "\"" + key + "\" needs a number for " + e.getKey();
        }
        return null;
    }
}
