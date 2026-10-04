package com.jams.relicforge.core.stats;

import java.util.Locale;

/**
 * The six core attributes players spend level points on (the depth pass, step 2). Each feeds
 * several derived stats ({@link StatRules}); gear can raise them too.
 */
public enum Attribute {
    /** Melee damage, max Stamina, physical power (touch strikes, conjured weapons, physical boons). */
    MIGHT,
    /** Attack speed, crit chance, cooldown recovery, a little movement speed. */
    FINESSE,
    /** Toughness (variant density: hearts never change), health and Stamina regeneration. */
    VITALITY,
    /** Element power (relic damage) and max Mana. */
    INTELLECT,
    /** Mana regeneration, healing power, reactive recovery, boon efficiency (smaller reserves). */
    SPIRIT,
    /** Status resistance, element resistance, a little armour and knockback resistance. */
    RESOLVE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
