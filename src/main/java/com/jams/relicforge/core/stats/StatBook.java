package com.jams.relicforge.core.stats;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How a player's stats change their relics, in the one effect language (core.compose): a
 * {@link RuleBook} of profile modifiers built from the stat values, so relic damage, cooldowns,
 * reactive recovery and boon reserves scale with the stat sheet the same way an artifact affix
 * would. Crit, healing power, resistances and status resistance act at the moment they matter
 * (the runtime reads them directly).
 */
public final class StatBook {
    private StatBook() {}

    /** @param values raw derived stat values (as the attributes report them) */
    public static RuleBook of(Map<String, Double> values) {
        List<ProfileModifier> mods = new ArrayList<>();
        double power = values.getOrDefault(Stats.ELEMENT_POWER, 0.0);
        if (power != 0) mods.add(ProfileModifier.multiply("damage", 1 + power, Scope.ALL));
        for (String e : Stats.ELEMENTS) {
            double own = values.getOrDefault(Stats.power(e), 0.0);
            if (own != 0) mods.add(ProfileModifier.multiply("damage", 1 + own, Scope.anyOf(ElementBook.kin(e).stream().map(k -> "element:" + k).toArray(String[]::new))));
        }
        double physical = values.getOrDefault(Stats.PHYSICAL_POWER, 0.0);
        if (physical != 0) {
            mods.add(ProfileModifier.multiply("damage", 1 + physical, Scope.anyOf("touch", "conjured", "martial")));
            mods.add(ProfileModifier.multiply("boon_magnitude", 1 + physical, Scope.anyOf("physical_boon")));
        }
        double cdr = Stats.get(values, Stats.COOLDOWN_RECOVERY);
        if (cdr > 0) mods.add(ProfileModifier.multiply("cooldown", 1 - cdr, Scope.ALL));
        double rr = Stats.get(values, Stats.REACTIVE_RECOVERY);
        if (rr > 0) mods.add(ProfileModifier.multiply("trigger_cooldown", 1 - rr, Scope.ALL));
        double eff = Stats.get(values, Stats.BOON_EFFICIENCY);
        if (eff > 0) mods.add(ProfileModifier.multiply("reserve", 1 - eff, Scope.ALL));
        return mods.isEmpty() ? RuleBook.EMPTY : new RuleBook(List.of(), mods);
    }

    /** A crit's damage multiplier: 1 + crit damage (+50% with nothing behind it). */
    public static double critMultiplier(Map<String, Double> values) {
        return 1 + Math.max(0, values.getOrDefault(Stats.CRIT_DAMAGE, Stats.def(Stats.CRIT_DAMAGE).base()));
    }

    /** Damage after the target's resistance to its element. */
    public static double resisted(Map<String, Double> values, String element, double amount) {
        return amount * (1 - Stats.resistanceTo(values, element));
    }

    /** A harmful status's duration after status resistance. */
    public static int statusTicks(Map<String, Double> values, int ticks) {
        return (int) Math.max(1, Math.round(ticks * (1 - Stats.get(values, Stats.STATUS_RESIST))));
    }
}
