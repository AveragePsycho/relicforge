package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Rules and profile modifiers that come from outside a relic (artifact affixes, set bonuses, the
 * stat sheet): the one language every system speaks. Each rule and modifier carries a scope, and
 * applies to the relics (or attacks) whose tags it matches. {@link #EMPTY} until those systems exist.
 */
public record RuleBook(List<MotifRule> rules, List<ProfileModifier> modifiers) {
    public static final RuleBook EMPTY = new RuleBook(List.of(), List.of());

    public RuleBook {
        rules = List.copyOf(rules);
        modifiers = List.copyOf(modifiers);
    }

    public RuleBook plus(RuleBook other) {
        if (other.isEmpty()) return this;
        if (isEmpty()) return other;
        List<MotifRule> r = new ArrayList<>(rules);
        r.addAll(other.rules);
        List<ProfileModifier> m = new ArrayList<>(modifiers);
        m.addAll(other.modifiers);
        return new RuleBook(r, m);
    }

    public boolean isEmpty() {
        return rules.isEmpty() && modifiers.isEmpty();
    }

    /** The rules that apply to a relic with these tags. */
    public List<MotifRule> rulesFor(Set<String> tags) {
        if (rules.isEmpty()) return List.of();
        List<MotifRule> out = new ArrayList<>();
        for (MotifRule r : rules) if (r.scope().matches(tags)) out.add(r);
        return out;
    }

    public double apply(String stat, double base, Set<String> tags) {
        return ProfileModifier.apply(stat, base, modifiers, tags);
    }
}
