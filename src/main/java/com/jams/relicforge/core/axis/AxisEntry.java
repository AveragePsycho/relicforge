package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Set;

/**
 * One option on one axis, e.g. the "beam" delivery or the "stack_threshold_payoff" motif.
 * Entries only describe what a relic is; the behaviour behind each id is implemented by the
 * effect primitives in the Minecraft layer, and entries will move to datapack JSON later.
 *
 * @param id          unique id within its axis, e.g. "beam"
 * @param axis        which axis this entry belongs to
 * @param weight      relative chance of being rolled
 * @param minRarity   lowest rarity allowed to roll it (Mythic-only deliveries etc.)
 * @param provides    tags this entry adds to the relic, e.g. "projectile", "damage", "stacks"
 * @param requiresAny if non-empty, at least one of these tags must already be on the relic
 * @param excludes    this entry cannot join a relic that already carries any of these tags
 * @param words       name fragments: nouns for deliveries, adjectives for elements, "of X" phrases for motifs
 * @param effects     for payloads written as data: the effect primitives it applies (empty for
 *                    built-in payloads, whose behaviour is in code under their id)
 * @param rules       for motifs written as data: when-conditions-actions rules (empty for built-in motifs)
 * @param description optional plain-language line a datapack can give its entry, shown in the explanation
 * @param projectile  how it shapes the relic's shot (rf201, core.cast.ProjectileSpec): a delivery or form sets its
 *                    flight, a motif or modifier adjusts it; {@code Tweak.NONE} for everything else
 * @param element     for elements: their colour, damage, look and what they borrow (rf206,
 *                    core.element.ElementSpec); {@code ElementSpec.NONE} for everything else
 * @param tweaks      number changes to its own relic (rf213, core.compose.ProfileModifier): "costs 40% less",
 *                    "hits 30% harder but waits half again as long"; any entry may carry them
 * @param boon        for boons written as data (rf213): its price and strength curve, or null for a built-in boon
 *                    (or one that leaves them at the defaults, core.role.Boons#dataSpec)
 * @param resource    for resources (rf238, core.resource.ResourceSpec): what it holds, how it fills and empties;
 *                    {@code ResourceSpec.NONE} for everything else
 * @param settings    for deliveries (rf240, core.cast.DeliverySpec): its shape, reach and numbers as data;
 *                    {@code DeliverySpec.NONE} for everything else (and for deliveries that leave it to their tags)
 * @param trigger     for triggers (rf241, core.role.TriggerSpec): what sets it off, as data; {@code TriggerSpec.NONE} for
 *                    everything else (and for the built-in triggers, whose behaviour is found by id)
 * @param conjure     for forms (rf242, core.conjure.FormSpec): the built-in form it's made like, its trick and numbers;
 *                    {@code FormSpec.NONE} for everything else (and for built-in forms as they come)
 * @param origin      provenance (rf279): a namespaced id like "relicforge:lobby" for an entry that belongs to one place
 *                    or boss and never rolls on an ordinary relic, or "" for an entry anyone can roll. The rolling
 *                    paths (RelicGenerator, Fusion, RankRules, Twins, RelicComposer) gate it; {@link #fits} does not
 */
public record AxisEntry(
        String id,
        AxisType axis,
        int weight,
        Rarity minRarity,
        Set<String> provides,
        Set<String> requiresAny,
        Set<String> excludes,
        List<String> words,
        List<EffectSpec> effects,
        List<MotifRule> rules,
        String description,
        com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile,
        com.jams.relicforge.core.element.ElementSpec element,
        List<com.jams.relicforge.core.compose.ProfileModifier> tweaks,
        com.jams.relicforge.core.role.Boons.Spec boon,
        com.jams.relicforge.core.resource.ResourceSpec resource,
        com.jams.relicforge.core.cast.DeliverySpec settings,
        com.jams.relicforge.core.role.TriggerSpec trigger,
        com.jams.relicforge.core.conjure.FormSpec conjure,
        String origin
) {
    public AxisEntry {
        if (axis == AxisType.PAYLOAD && effects != null) {
            // rf251: a payload's press gates say what it can't join (core.cast.PressRules), written as data or not.
            provides = com.jams.relicforge.core.cast.PressRules.provides(effects, provides);
            excludes = com.jams.relicforge.core.cast.PressRules.excludes(effects, excludes);
            excludes = com.jams.relicforge.core.resource.ResourceRules.excludes(effects, excludes); // rf259
        }
        provides = Set.copyOf(provides);
        requiresAny = Set.copyOf(requiresAny);
        excludes = Set.copyOf(excludes);
        words = List.copyOf(words);
        effects = List.copyOf(effects);
        rules = List.copyOf(rules);
        description = description == null ? "" : description;
        if (projectile == null) projectile = com.jams.relicforge.core.cast.ProjectileSpec.Tweak.NONE;
        if (element == null) element = com.jams.relicforge.core.element.ElementSpec.NONE;
        tweaks = tweaks == null ? List.of() : List.copyOf(tweaks);
        if (resource == null) resource = com.jams.relicforge.core.resource.ResourceSpec.NONE;
        if (settings == null) settings = com.jams.relicforge.core.cast.DeliverySpec.NONE;
        if (trigger == null) trigger = com.jams.relicforge.core.role.TriggerSpec.NONE;
        if (conjure == null) conjure = com.jams.relicforge.core.conjure.FormSpec.NONE;
        origin = origin == null ? "" : origin;
    }

    /** An entry anyone can roll (every entry before rf279). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element,
                     List<com.jams.relicforge.core.compose.ProfileModifier> tweaks, com.jams.relicforge.core.role.Boons.Spec boon,
                     com.jams.relicforge.core.resource.ResourceSpec resource, com.jams.relicforge.core.cast.DeliverySpec settings,
                     com.jams.relicforge.core.role.TriggerSpec trigger, com.jams.relicforge.core.conjure.FormSpec conjure) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                tweaks, boon, resource, settings, trigger, conjure, "");
    }

    /** An entry that isn't a form written as data (every entry before rf242). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element,
                     List<com.jams.relicforge.core.compose.ProfileModifier> tweaks, com.jams.relicforge.core.role.Boons.Spec boon,
                     com.jams.relicforge.core.resource.ResourceSpec resource, com.jams.relicforge.core.cast.DeliverySpec settings,
                     com.jams.relicforge.core.role.TriggerSpec trigger) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                tweaks, boon, resource, settings, trigger, com.jams.relicforge.core.conjure.FormSpec.NONE);
    }

    /** An entry that isn't a trigger written as data (every entry before rf241). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element,
                     List<com.jams.relicforge.core.compose.ProfileModifier> tweaks, com.jams.relicforge.core.role.Boons.Spec boon,
                     com.jams.relicforge.core.resource.ResourceSpec resource, com.jams.relicforge.core.cast.DeliverySpec settings) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                tweaks, boon, resource, settings, com.jams.relicforge.core.role.TriggerSpec.NONE);
    }

    /** An entry without delivery settings (every entry before rf240). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element,
                     List<com.jams.relicforge.core.compose.ProfileModifier> tweaks, com.jams.relicforge.core.role.Boons.Spec boon,
                     com.jams.relicforge.core.resource.ResourceSpec resource) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                tweaks, boon, resource, com.jams.relicforge.core.cast.DeliverySpec.NONE);
    }

    /** An entry that isn't a resource (every entry before rf238). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element,
                     List<com.jams.relicforge.core.compose.ProfileModifier> tweaks, com.jams.relicforge.core.role.Boons.Spec boon) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                tweaks, boon, com.jams.relicforge.core.resource.ResourceSpec.NONE);
    }

    /** An entry without tweaks or a boon block (every entry before rf213). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile, com.jams.relicforge.core.element.ElementSpec element) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, element,
                List.of(), null);
    }

    /** An entry that isn't an element written as data (every entry before rf206). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description,
                     com.jams.relicforge.core.cast.ProjectileSpec.Tweak projectile) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                com.jams.relicforge.core.element.ElementSpec.NONE);
    }

    /** An entry that leaves the relic's shot alone (every entry before rf201). */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words, List<EffectSpec> effects, List<MotifRule> rules, String description) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description,
                com.jams.relicforge.core.cast.ProjectileSpec.Tweak.NONE);
    }

    /** An entry whose behaviour is built into the code, found by its id. */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, List.of(), List.of(), "");
    }

    /** The same entry shaping the relic's shot with {@code tweak}. */
    public AxisEntry withProjectile(com.jams.relicforge.core.cast.ProjectileSpec.Tweak tweak) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, tweak, element, tweaks, boon, resource, settings, trigger, conjure, origin);
    }

    /** The same element with {@code spec} as its element block. */
    public AxisEntry withElement(com.jams.relicforge.core.element.ElementSpec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile, spec, tweaks, boon, resource, settings, trigger, conjure, origin);
    }

    /** The same entry changing its relic's numbers by {@code changes}. */
    public AxisEntry withTweaks(List<com.jams.relicforge.core.compose.ProfileModifier> changes) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, changes, boon, resource, settings, trigger, conjure, origin);
    }

    /** The same boon with {@code spec} as its price and strength. */
    public AxisEntry withBoon(com.jams.relicforge.core.role.Boons.Spec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, tweaks, spec, resource, settings, trigger, conjure, origin);
    }

    /** The same resource with {@code spec} as its resource block. */
    public AxisEntry withResource(com.jams.relicforge.core.resource.ResourceSpec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, tweaks, boon, spec, settings, trigger, conjure, origin);
    }

    /** The same delivery with {@code spec} as its settings. */
    public AxisEntry withSettings(com.jams.relicforge.core.cast.DeliverySpec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, tweaks, boon, resource, spec, trigger, conjure, origin);
    }

    /** The same trigger with {@code spec} as its settings. */
    public AxisEntry withTrigger(com.jams.relicforge.core.role.TriggerSpec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, tweaks, boon, resource, settings, spec, conjure, origin);
    }

    /** The same form with {@code spec} as its settings. */
    public AxisEntry withConjure(com.jams.relicforge.core.conjure.FormSpec spec) {
        return new AxisEntry(id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description, projectile,
                element, tweaks, boon, resource, settings, trigger, spec, origin);
    }

    /** The same entry belonging to {@code id} (rf279), e.g. "relicforge:lobby"; "" for an ordinary entry. */
    public AxisEntry withOrigin(String id) {
        return new AxisEntry(this.id, axis, weight, minRarity, provides, requiresAny, excludes, words, effects, rules, description,
                projectile, element, tweaks, boon, resource, settings, trigger, conjure, id);
    }

    /** True for an entry with a provenance (rf279): it rolls only where its origin is asked for or inherited. */
    public boolean hasOrigin() {
        return !origin.isEmpty();
    }

    /** True for entries defined by data (effects or rules) rather than built-in behaviour. */
    public boolean composed() {
        return !effects.isEmpty() || !rules.isEmpty();
    }

    /** Whether this entry may be added to a relic of {@code rarity} that currently carries {@code tags}. */
    public boolean fits(Rarity rarity, Set<String> tags) {
        if (!rarity.atLeast(minRarity)) return false;
        for (String t : excludes) if (tags.contains(t)) return false;
        if (requiresAny.isEmpty()) return true;
        for (String t : requiresAny) if (tags.contains(t)) return true;
        return false;
    }
}
