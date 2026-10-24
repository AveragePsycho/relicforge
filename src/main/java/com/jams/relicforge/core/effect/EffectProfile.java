package com.jams.relicforge.core.effect;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * How a relic behaves beyond its raw numbers: its affliction, motifs and behavioural modifiers.
 * Derived deterministically from the genome (the payoff and secondary are rolled from its seed),
 * so client and server agree and the same relic always behaves the same way.
 *
 * Damage-style fractions are relative to {@link com.jams.relicforge.core.cast.CastProfile#damage()}.
 */
public record EffectProfile(
        // --- afflictions -----------------------------------------------------------------
        boolean stacking,              // stacking_affliction payload
        String stackName,              // e.g. "Water Erosion"
        String payoff,                 // the PAYOFF entry's id; "" unless the stack_threshold_payoff motif is active
        String payoffName,             // e.g. "Water Cascade"
        int threshold,                 // stacks the payoff fires at
        int maxStacks,
        double stackDpsFraction,       // per stack, per second
        int stackDurationTicks,
        int exposureTicksPerStack,     // continuous beam exposure needed per extra stack
        boolean dot,                   // damage_over_time payload
        double dotDpsFraction,
        int dotDurationTicks,
        // --- motifs ----------------------------------------------------------------------
        SecondaryKind secondary,       // null unless secondary_activation is active
        boolean split,
        boolean echo,
        boolean delayedDetonation,
        boolean residue,
        int residueTicks,
        boolean lingeringZone,         // the delivery leaves a zone (rain, flask puddles)
        int zoneTicks,
        double zoneIntensity,          // share of a full hit the zone applies each second
        boolean execute,
        boolean overcharge,
        boolean chainReaction,
        boolean shatter,
        boolean damageToHealing,
        // --- behavioural modifiers --------------------------------------------------------
        boolean armorPiercing,
        boolean touchStatCheck,
        boolean homing,
        boolean permanentTerrain,
        int spikeCount,
        // --- composed motifs (rules from data) ------------------------------------------------
        List<MotifRule> rules,
        // --- the payoff, as rules (core.compose): fired when the stacks reach the threshold ---------
        List<MotifRule> payoffRules,
        double cascadeBase,             // >0 if the payoff cascades: this relic's damage x base per stack past the threshold
        int stacksPerHit                // stacks each hit adds (1; rule books can raise it)
) {
    public static final int THRESHOLD = 5;
    public static final int ECHO_DELAY_TICKS = 30;
    public static final double ECHO_POWER = 0.5;
    public static final int DETONATION_DELAY_TICKS = 40;
    public static final double EXECUTE_HEALTH_FRACTION = 0.3;
    public static final int OVERCHARGE_MAX_TICKS = 40;
    public static final int SECONDARY_WINDOW_TICKS = 200;
    public static final double HEALING_SHARE = 0.25;

    /**
     * Share of the profile's damage each payload contributes to a hit itself. The rest of a
     * damage-over-time or stacking payload's damage comes from its affliction afterwards.
     */
    public static double hitShare(String payload) {
        return switch (payload) {
            case "burst_damage" -> 1.0;
            case "terrain_spikes" -> 0.8;
            case "stacking_affliction" -> 0.35;
            case "damage_over_time", "ignite" -> 0.3;
            default -> 0.0;
        };
    }

    public static double hitShare(List<String> payloads) {
        double share = 0;
        for (String p : payloads) share += hitShare(p);
        return share;
    }

    /** As {@link #hitShare(List)}, counting the "damage" primitives of payloads written as data too. */
    public static double hitShare(List<String> payloads, AxisPool pool) {
        return hitShare(payloads, pool, com.jams.relicforge.core.compose.Scaling.Scale.BASE);
    }

    /** As {@link #hitShare(List, AxisPool)}, a damage share that grows worked out at {@code at} (rf239). */
    public static double hitShare(List<String> payloads, AxisPool pool, com.jams.relicforge.core.compose.Scaling.Scale at) {
        double share = 0;
        for (String p : payloads) {
            share += hitShare(p);
            share += pool.get(AxisType.PAYLOAD, p).map(e -> Primitives.hitShare(com.jams.relicforge.core.compose.Scaling.resolve(e.effects(), at))).orElse(0.0);
        }
        return share;
    }

    /** rf282: the damage type a relic's payloads say its hit deals ({@link Primitives#hitType}), or "" for its element's. */
    public static String hitType(List<String> payloads, AxisPool pool) {
        for (String p : payloads) {
            String t = pool.get(AxisType.PAYLOAD, p).map(e -> Primitives.hitType(e.effects())).orElse("");
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    /** The rules of the relic's composed motifs and (rf243) modifiers (active ones only). */
    static List<MotifRule> rulesOf(RelicGenome g, AxisPool pool) {
        List<MotifRule> out = new ArrayList<>();
        for (String m : g.activeMotifs()) pool.get(AxisType.MOTIF, m).ifPresent(e -> out.addAll(e.rules()));
        for (String m : g.activeModifiers()) pool.get(AxisType.MODIFIER, m).ifPresent(e -> out.addAll(e.rules()));
        // A touched relic's Graft (the Annex, step 7c) rides its casts, grown with its level.
        if (g.rank().hasGraft()) out.addAll(com.jams.relicforge.core.rank.Grafts.live(g.rank().graft(), g.level()));
        return out;
    }

    /** All the rules' actions of one type, e.g. every "power" a cast would get. */
    public List<EffectSpec> actions(String when, String type) {
        List<EffectSpec> out = new ArrayList<>();
        for (MotifRule r : rules) if (r.when().equals(when)) for (EffectSpec a : r.actions()) if (a.type().equals(type)) out.add(a);
        return out;
    }

    public boolean hasPayoff() {
        return !payoff.isEmpty();
    }

    public boolean cascades() {
        return cascadeBase > 0;
    }

    /** Damage multiplier for this relic on a target carrying {@code stacks} of its affliction. */
    public double cascadeMultiplier(int stacks) {
        return cascades() ? AfflictionState.cascadeMultiplier(stacks, threshold, cascadeBase) : 1.0;
    }

    public static EffectProfile of(RelicGenome g, AxisPool pool) {
        return of(g, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY);
    }

    /**
     * With the rules and modifiers in {@code book} that match the relic (artifact affixes, set
     * bonuses, stats): its rules join the relic's own, and stack_duration, threshold and
     * stacks_per_hit apply.
     */
    public static EffectProfile of(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book) {
        return of(g, pool, book, 1);
    }

    /** As {@link #of(RelicGenome, AxisPool, com.jams.relicforge.core.compose.RuleBook)}, its rules' numbers grown for a caster of {@code level} (rf239). */
    public static EffectProfile of(RelicGenome g, AxisPool pool, com.jams.relicforge.core.compose.RuleBook book, int level) {
        book = com.jams.relicforge.core.compose.RelicTweaks.with(book, g, pool); // its own entries' tweaks (rf213)
        List<String> motifs = g.activeMotifs();
        // Grenades burst instead of leaving a puddle.
        boolean lingers = pool.get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides().contains("lingers")).orElse(false)
                && !com.jams.relicforge.core.conjure.FormSpec.look(pool, g.form()).equals("grenade");
        List<String> modifiers = g.activeModifiers();
        String element = g.elements().isEmpty() ? "" : g.elements().get(0);
        double durationScale = modifiers.contains("extended_duration") ? 1.5 : 1.0;

        java.util.Set<String> tags = book.isEmpty() ? java.util.Set.of() : com.jams.relicforge.core.compose.RelicTags.of(g, pool);
        boolean stacking = g.payloads().contains("stacking_affliction");
        AxisEntry payoff = stacking && motifs.contains("stack_threshold_payoff") ? rollPayoff(pool, g.seed(), element) : null;
        List<MotifRule> payoffRules = payoff == null ? List.of() : payoff.rules();
        int threshold = THRESHOLD;
        double cascadeBase = 0;
        int extraStacks = 0;
        for (MotifRule r : payoffRules) {
            if (r.when().equals("stacks_reached")) threshold = r.threshold();
            for (EffectSpec a : r.actions()) {
                if (a.type().equals("cascade")) {
                    cascadeBase = Math.max(1.0001, a.num("base", 3));
                    extraStacks = Math.max(extraStacks, a.integer("extra_stacks", 2));
                }
            }
        }
        if (!book.isEmpty()) threshold = Math.max(1, (int) Math.round(book.apply("threshold", threshold, tags)));
        int maxStacks = threshold + extraStacks;
        double stackScale = book.isEmpty() ? 1 : Math.max(0.1, book.apply("stack_duration", 1, tags));
        List<MotifRule> rules = rulesOf(g, pool);
        if (!book.isEmpty()) {
            rules = new ArrayList<>(rules);
            rules.addAll(book.rulesFor(tags));
        }
        // rf239: numbers that grow with the relic's rarity and its caster's level (core.compose.Scaling).
        rules = com.jams.relicforge.core.compose.Scaling.resolveRules(rules, new com.jams.relicforge.core.compose.Scaling.Scale(com.jams.relicforge.core.rank.Transcendence.tier(g), level));

        SecondaryKind secondary = null;
        if (motifs.contains("secondary_activation")) {
            // Detonating needs stacks to detonate; otherwise it's always the healing conversion.
            secondary = stacking && new SeededRandom(Seeds.combine(g.seed(), Seeds.ofString("secondary"))).chance(0.5)
                    ? SecondaryKind.DETONATE : SecondaryKind.CONVERT;
        }

        String prefix = stackPrefix(element);
        return new EffectProfile(
                stacking,
                prefix + " " + stackNoun(element),
                payoff == null ? "" : payoff.id(),
                payoff == null ? "" : prefix + " " + displayName(payoff),
                threshold,
                maxStacks,
                0.04,
                (int) Math.round(160 * durationScale * stackScale),
                60,
                g.payloads().contains("damage_over_time"),
                0.12,
                (int) Math.round(100 * durationScale),
                secondary,
                motifs.contains("split_cast"),
                motifs.contains("echo_recast"),
                motifs.contains("delayed_detonation"),
                motifs.contains("lingering_residue"),
                (int) Math.round(100 * durationScale),
                lingers,
                // Rain and puddles last longer at higher rarity (StainSlayer's lasts a full minute at Fabled);
                // the residue motif doubles it.
                (int) Math.round(20 * (4 + 3 * g.rarity().ordinal()) * durationScale
                        * (motifs.contains("lingering_residue") ? 2 : 1)),
                0.25,
                motifs.contains("execute_threshold"),
                motifs.contains("overcharge"),
                motifs.contains("chain_reaction"),
                motifs.contains("on_shatter_trigger"),
                motifs.contains("damage_to_healing"),
                modifiers.contains("armor_piercing"),
                modifiers.contains("touch_stat_check"),
                modifiers.contains("homing"),
                modifiers.contains("permanent_terrain"),
                Math.min(10, 2 + g.level() / 2),
                List.copyOf(rules),
                payoffRules,
                cascadeBase,
                book.isEmpty() ? 1 : Math.max(1, (int) Math.round(book.apply("stacks_per_hit", 1, tags))));
    }

    /**
     * The payoff rolled from the seed among the PAYOFF entries, each four times likelier when it
     * {@code suits:} the primary element. With the shipped entries this is exactly the old roll.
     */
    static AxisEntry rollPayoff(AxisPool pool, long seed, String element) {
        List<AxisEntry> options = pool.entries(AxisType.PAYOFF);
        if (options.isEmpty()) return null;
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, Seeds.ofString("payoff")));
        return rng.pickWeighted(options, e -> Math.max(0, e.weight()) * (e.provides().contains("suits:" + ElementBook.base(element)) ? 4 : 1));
    }

    /** A payoff's display noun: its first word, or its id made readable. */
    static String displayName(AxisEntry payoff) {
        if (!payoff.words().isEmpty()) return payoff.words().get(0);
        String id = payoff.id();
        return id.isEmpty() ? "" : Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
    }

    static String stackPrefix(String element) {
        return com.jams.relicforge.core.element.ElementBook.stackPrefix(element);
    }

    static String stackNoun(String element) {
        return com.jams.relicforge.core.element.ElementBook.stackNoun(element);
    }
}
