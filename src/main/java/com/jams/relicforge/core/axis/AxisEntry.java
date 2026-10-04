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
        String description
) {
    public AxisEntry {
        provides = Set.copyOf(provides);
        requiresAny = Set.copyOf(requiresAny);
        excludes = Set.copyOf(excludes);
        words = List.copyOf(words);
        effects = List.copyOf(effects);
        rules = List.copyOf(rules);
        description = description == null ? "" : description;
    }

    /** An entry whose behaviour is built into the code, found by its id. */
    public AxisEntry(String id, AxisType axis, int weight, Rarity minRarity, Set<String> provides, Set<String> requiresAny,
                     Set<String> excludes, List<String> words) {
        this(id, axis, weight, minRarity, provides, requiresAny, excludes, words, List.of(), List.of(), "");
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
