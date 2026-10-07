package com.jams.relicforge.core.alchemy;

import java.util.Objects;

/**
 * One thing a brew does (rf106).
 *
 * @param aspect the aspect ({@link Aspects})
 * @param value  what it is worth: a facet's value at full stacks (as in a signature), a reserve's share of its
 *               maximum restored at once, an elixir's points, cleanse's count of afflictions stripped; 0 for an
 *               oddity
 * @param ticks  how long it lasts on a draught (a splash lasts a third; a reserve's tail is fixed)
 */
public record BrewEffect(String aspect, double value, int ticks) {
    public BrewEffect {
        Objects.requireNonNull(aspect);
    }

    public Aspects.Kind kind() {
        return Aspects.kind(aspect);
    }
}
