package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Objects;

/**
 * A finished potion (rf106): what a flask holds. The item layer writes it to NBT field by field.
 *
 * @param seed      identity: stacks from the same brew share one entry on the stack display
 * @param name      display name ("Draught of Warding and Mending")
 * @param rarity    its rank
 * @param quality   how well it was brewed
 * @param form      draught, splash or oil
 * @param base      the liquid it was steeped in
 * @param elements  its elements, leading one first (its colour)
 * @param effects   what it does
 * @param toxicity  toxicity a draught adds to the drinker
 * @param keepDays  days it keeps full strength before it starts to fade (the seal)
 * @param sealWhen  a When rune carved into the seal ("" for none): the flask drinks itself when it fires
 * @param sealHow   a How rune beside it ("" for none)
 */
public record Brew(long seed, String name, Rarity rarity, Quality quality, Form form, Base base, List<String> elements,
                   List<BrewEffect> effects, double toxicity, int keepDays, String sealWhen, String sealHow) {

    public Brew {
        Objects.requireNonNull(rarity);
        Objects.requireNonNull(quality);
        Objects.requireNonNull(form);
        Objects.requireNonNull(base);
        name = Objects.requireNonNullElse(name, "");
        elements = List.copyOf(elements);
        effects = List.copyOf(effects);
        sealWhen = Objects.requireNonNullElse(sealWhen, "");
        sealHow = Objects.requireNonNullElse(sealHow, "");
    }

    public String element() {
        return elements.isEmpty() ? "" : elements.get(0);
    }

    public boolean sealed() {
        return !sealWhen.isEmpty();
    }

    public BrewEffect effect(String aspect) {
        for (BrewEffect e : effects) if (e.aspect().equals(aspect)) return e;
        return null;
    }

    public boolean has(Aspects.Kind kind) {
        for (BrewEffect e : effects) if (e.kind() == kind) return true;
        return false;
    }

    public Brew withForm(Form f) {
        return new Brew(seed, Brewing.name(f, effects), rarity, quality, f, base, elements, effects, toxicity, keepDays, sealWhen, sealHow);
    }

    public Brew withSeal(String when, String how) {
        return new Brew(seed, name, rarity, quality, form, base, elements, effects, toxicity, keepDays, when, how);
    }

    /**
     * Strength left after {@code daysOld} days: full while it keeps, then a tenth less a day, never below half.
     */
    public double freshness(double daysOld) {
        if (daysOld <= keepDays) return 1;
        return Math.max(0.5, 1 - 0.1 * (daysOld - keepDays));
    }
}
