package com.jams.relicforge.core.compose;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A rule written as data, the one language of relic motifs, threshold payoffs, artifact affixes and
 * set bonuses: when something happens (and the conditions hold), to what (the scope), do these actions.
 *
 * @param when       a trigger from {@link Primitives#WHEN}: cast, hit, crit, kill, stacks_applied,
 *                   stacks_reached, and the reactive triggers (struck, block, ...)
 * @param conditions any of: "chance" (0..1), "every" (every Nth cast of this relic),
 *                   "health_below" (caster's health fraction), "still_for" (ticks the caster has
 *                   stood still), "idle_for" (seconds since this relic was last cast), "stacks" (for stacks_reached: the count it fires at; for
 *                   stacks_applied: at least this many), and the target, caster and world
 *                   conditions of {@link Conditions} (rf203)
 * @param actions    effect primitives and motif actions (see {@link Primitives})
 * @param scope      which relics or attacks it applies to; a relic's own rules always apply to it
 */
public record MotifRule(String when, Map<String, Object> conditions, List<EffectSpec> actions, Scope scope) {
    public MotifRule {
        conditions = Collections.unmodifiableMap(new LinkedHashMap<>(conditions));
        actions = List.copyOf(actions);
        scope = scope == null ? Scope.ALL : scope;
    }

    public MotifRule(String when, Map<String, Object> conditions, List<EffectSpec> actions) {
        this(when, conditions, actions, Scope.ALL);
    }

    public static MotifRule of(String when, Map<String, Object> conditions, EffectSpec... actions) {
        return new MotifRule(when, conditions, List.of(actions));
    }

    /** A condition's number; one that grows ({@link Scaling}) and isn't worked out yet reads as its base. */
    public double cond(String key, double fallback) {
        Object v = conditions.get(key);
        if (v instanceof Number n) return n.doubleValue();
        return Scaling.scaled(v) ? Scaling.value((Map<?, ?>) v, Scaling.Scale.BASE) : fallback;
    }

    public boolean has(String key) {
        return conditions.containsKey(key);
    }

    /** Whether the rule asks about the target (and so never holds without one). */
    public boolean asksTarget() {
        return conditions.keySet().stream().anyMatch(Conditions.TARGET_KEYS::contains);
    }

    /**
     * What the situation was when the rule was checked: the caster's numbers, {@code stacks} for stack
     * triggers, and what {@link Conditions} can ask about the caster ({@code self}), the creature the
     * rule is about ({@code target}, null for none) and the world.
     */
    public record Situation(double roll, int castCount, double healthFraction, int stillTicks, int stacks,
                            Conditions.Subject self, Conditions.Subject target, Conditions.World world, long idleTicks) {
        public Situation {
            self = self == null ? Conditions.Subject.UNKNOWN : self;
            world = world == null ? Conditions.World.UNKNOWN : world;
        }

        /** Without knowing when the relic was last cast (as long ago as could be). */
        public Situation(double roll, int castCount, double healthFraction, int stillTicks, int stacks,
                         Conditions.Subject self, Conditions.Subject target, Conditions.World world) {
            this(roll, castCount, healthFraction, stillTicks, stacks, self, target, world, Long.MAX_VALUE);
        }

        /** The same moment, the relic last cast {@code ticks} ago (Nether/End step 7: the pressure motif's "idle_for"). */
        public Situation idle(long ticks) {
            return new Situation(roll, castCount, healthFraction, stillTicks, stacks, self, target, world, ticks);
        }

        public Situation(double roll, int castCount, double healthFraction, int stillTicks, int stacks) {
            this(roll, castCount, healthFraction, stillTicks, stacks, null, null, null);
        }

        public Situation(double roll, int castCount, double healthFraction, int stillTicks) {
            this(roll, castCount, healthFraction, stillTicks, 0);
        }

        /** The same moment with another roll (rf453: whether only the chance failed a rule). */
        public Situation withRoll(double r) {
            return new Situation(r, castCount, healthFraction, stillTicks, stacks, self, target, world, idleTicks);
        }
    }

    /** Whether the conditions hold. {@code castCount} counts this cast (the first cast is 1). */
    public boolean passes(Situation s) {
        if (has("chance") && s.roll() >= cond("chance", 1)) return false;
        if (has("every")) {
            int n = Math.max(1, (int) Math.round(cond("every", 1)));
            if (s.castCount() <= 0 || s.castCount() % n != 0) return false;
        }
        if (has("health_below") && s.healthFraction() >= cond("health_below", 1)) return false;
        if (has("health_above") && s.healthFraction() <= cond("health_above", 0)) return false;
        if (has("still_for") && s.stillTicks() < cond("still_for", 0)) return false;
        if (has("idle_for") && s.idleTicks() < cond("idle_for", 0) * 20) return false;
        if (has("stacks") && when.equals("stacks_applied") && s.stacks() < cond("stacks", 0)) return false;
        return Conditions.hold(conditions, s.self(), s.target(), s.world());
    }

    /**
     * For a stacks_reached rule: whether going from {@code before} to {@code after} stacks reaches its
     * count (default {@link #DEFAULT_THRESHOLD}). It fires once per crossing, not on every stack after.
     */
    public boolean reachedBy(int before, int after) {
        int at = Math.max(1, (int) Math.round(cond("stacks", DEFAULT_THRESHOLD)));
        return before < at && after >= at;
    }

    /** The stack count a stacks_reached rule fires at. */
    public int threshold() {
        return Math.max(1, (int) Math.round(cond("stacks", DEFAULT_THRESHOLD)));
    }

    public static final int DEFAULT_THRESHOLD = 5;

    /** Only rules with no per-cast bookkeeping also apply to channel and toggle pulses. */
    public boolean appliesToPulses() {
        return when.equals("cast") && !has("every") && !has("chance")
                && actions.stream().allMatch(a -> a.type().equals("power"));
    }
}
