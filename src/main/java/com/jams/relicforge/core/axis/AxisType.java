package com.jams.relicforge.core.axis;

import java.util.Locale;

/** The independent axes a relic is composed from. */
public enum AxisType {
    /** How the power reaches the world: beam, bolt, eruption, rain zone, touch... */
    DELIVERY,
    /** What it does on contact: damage, damage over time, drains, afflictions, terrain... */
    PAYLOAD,
    /** Its signature rule: stack thresholds, secondary activations, on-shatter triggers... */
    MOTIF,
    /** Twists and tuning: armor piercing, enemies only, permanent terrain... */
    MODIFIER,
    /** Flavour, visuals and synergies: water, fire, ice... */
    ELEMENT,
    /**
     * The shape a conjured relic takes: greataxe, bow, glyph, pillar... Only conjured deliveries
     * roll one; it brings its own behaviour, motifs and name ("Frostfang Greataxe").
     */
    FORM,
    /**
     * How the relic is used: active (cast), reactive (fires by itself on a trigger) or passive
     * (always on, with a boon). Rare and up can carry two (core.role.Roles).
     */
    ROLE,
    /** What a passive relic does while equipped: glide, night sight, magnetism... (core.role.Boons). */
    BOON,
    /** What sets a reactive relic off: being struck, low health, a kill... (core.role.Triggers). */
    TRIGGER,
    /**
     * What a stacking affliction does when it reaches its threshold (Cascade, Prison, Rupture,
     * Sunder...): not rolled onto relics as an axis of their own, but picked from the relic's seed
     * when it has the stack_threshold_payoff motif. Each entry is rules on "stacks_reached";
     * {@code suits:<element>} tags make it four times likelier for that element.
     */
    PAYOFF,
    /**
     * A resource beside Mana and Stamina (rf238: rage, heat, souls, charges; core.resource.ResourceSpec): not rolled
     * onto relics, but used by the relics whose effects spend or gain it.
     */
    RESOURCE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
