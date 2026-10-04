package com.jams.relicforge.core.effect;

/** What sneak + cast does for a relic with the secondary_activation motif. */
public enum SecondaryKind {
    /** For a while, a share of this relic's damage heals the caster and nearby allies (pH Balance). */
    CONVERT,
    /** Every nearby creature carrying this relic's stacks takes a burst that consumes them. */
    DETONATE
}
