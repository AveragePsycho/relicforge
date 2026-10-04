package com.jams.relicforge.core.stats;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The character sheet's derived-stat lines, each with where its value comes from: so many from each
 * attribute, the rest from gear and effects. Pure, so the screen just formats it.
 */
public final class StatSheet {
    private StatSheet() {}

    /**
     * @param raw       the stat's value before its soft cap (attributes plus everything else)
     * @param effective what it does after the cap
     * @param fromAttributes the part each attribute supplies
     * @param other     the rest: gear, effects, other mods
     */
    public record Line(String stat, double raw, double effective, Map<Attribute, Double> fromAttributes, double other) {}

    /**
     * @param attributes core attribute values (points plus gear)
     * @param values     derived stat values as the game reports them (their attribute totals, which
     *                   already include what the attributes feed)
     */
    public static List<Line> of(Map<Attribute, Double> attributes, Map<String, Double> values) {
        List<Line> out = new ArrayList<>();
        for (Stats.Def d : Stats.all()) {
            double raw = values.getOrDefault(d.id(), d.base());
            Map<Attribute, Double> from = new EnumMap<>(Attribute.class);
            double fed = 0;
            for (Attribute a : Attribute.values()) {
                StatRules.Feed f = StatRules.feedOf(a, d.id());
                if (f == null) continue;
                double part = attributes.getOrDefault(a, 0.0) * f.perPoint();
                if (part != 0) {
                    from.put(a, part);
                    fed += part;
                }
            }
            double other = raw - d.base() - fed;
            if (Math.abs(raw - d.base()) < 1e-9 && from.isEmpty()) continue; // nothing to say
            out.add(new Line(d.id(), raw, Stats.effective(d.id(), raw), from, Math.abs(other) < 1e-9 ? 0 : other));
        }
        return out;
    }
}
