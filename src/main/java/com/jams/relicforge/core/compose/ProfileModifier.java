package com.jams.relicforge.core.compose;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A number change to relics in its scope, applied when their profiles are worked out (not an
 * event): "bolts fire +1 projectile", "reactive cooldowns -20%", "fire relics' stacks last 50%
 * longer". Written as {@code {"stat": "cooldown", "multiply": 0.8, "for": {"any": ["role:reactive"]}}}
 * or with {@code "add"}. All adds to a stat apply before all multiplies.
 *
 * <p>Stats ({@link #STATS}):
 * <ul>
 *   <li>cast: cost, cooldown, damage, range, radius, targets (extra targets / projectiles), angle (degrees across a
 *       cone or arc), hop (blocks a chain jumps);</li>
 *   <li>shots (rf257, core.cast.ProjectileSpec): pierce, bounces, fragments;</li>
 *   <li>afflictions: stack_duration, stacks_per_hit, threshold (stacks a payoff needs);</li>
 *   <li>roles: trigger_cooldown, trigger_cost, boon_magnitude, reserve.</li>
 * </ul>
 */
public record ProfileModifier(String stat, double add, double multiply, Scope scope, double perTier) {
    public static final List<String> STATS = List.of("cost", "cooldown", "damage", "range", "radius", "targets",
            "angle", "hop", "pierce", "bounces", "fragments",
            "stack_duration", "stacks_per_hit", "threshold", "trigger_cooldown", "trigger_cost", "boon_magnitude", "reserve");

    public ProfileModifier {
        scope = scope == null ? Scope.ALL : scope;
    }

    public ProfileModifier(String stat, double add, double multiply, Scope scope) {
        this(stat, add, multiply, scope, 0);
    }

    /**
     * rf261: {@code "per_tier"} grows the change with its relic's rarity (Common 0 to Mythic 4): the add, or else the
     * multiply, goes up by that much a tier (negative to go down): {@code {"stat": "damage", "multiply": 1.2, "per_tier": 0.05}}
     * is x1.2 at Common and x1.4 at Mythic. Only a relic's own tweaks grow; it reads as written anywhere else.
     */
    public ProfileModifier at(int tier) {
        if (perTier == 0) return this;
        double grow = perTier * Math.max(0, tier);
        return add != 0 ? new ProfileModifier(stat, add + grow, multiply, scope) : new ProfileModifier(stat, add, Math.max(0, multiply + grow), scope);
    }

    public static ProfileModifier add(String stat, double amount, Scope scope) {
        return new ProfileModifier(stat, amount, 1, scope);
    }

    public static ProfileModifier multiply(String stat, double factor, Scope scope) {
        return new ProfileModifier(stat, 0, factor, scope);
    }

    /** {@code base} after every modifier for {@code stat} whose scope matches {@code tags}. */
    public static double apply(String stat, double base, List<ProfileModifier> mods, Set<String> tags) {
        if (mods.isEmpty()) return base;
        double add = 0, mult = 1;
        for (ProfileModifier m : mods) {
            if (!m.stat().equals(stat) || !m.scope().matches(tags)) continue;
            add += m.add();
            mult *= m.multiply();
        }
        return (base + add) * mult;
    }

    public static ProfileModifier read(Map<String, Object> j) {
        String stat = j.get("stat") instanceof String s ? s : "";
        double add = j.get("add") instanceof Number n ? n.doubleValue() : 0;
        double mult = j.get("multiply") instanceof Number n ? n.doubleValue() : 1;
        double perTier = j.get("per_tier") instanceof Number n ? n.doubleValue() : 0;
        return new ProfileModifier(stat, add, mult, Scope.read(j.get("for")), perTier);
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("stat", stat);
        if (add != 0) j.put("add", add);
        if (multiply != 1) j.put("multiply", multiply);
        if (perTier != 0) j.put("per_tier", perTier);
        if (!scope.isAll()) j.put("for", scope.write());
        return j;
    }
}
