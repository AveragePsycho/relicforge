package com.jams.relicforge.core.artifact;

import java.util.Locale;

/**
 * How heavy a piece of armour is: what it's built like, not what it's made of (the material still
 * scales it). An armour base names its class with a {@code "class:<id>"} tag. Light classes carry
 * little armour and lean towards casting and movement; heavy ones carry a lot and a burden (base
 * numbers "move_speed" and "stamina_regen", negative, worn per piece and lightened by good work).
 *
 * <p>Iron-equivalent armour per full set, for scale (vanilla: leather 7, chain 12, iron 15,
 * diamond 20): cloth 5.5, leather 8.5, chain 12, scale 14, plate 17, heavy plate 17. Heavy plate
 * can't carry more armour than plate (the best plate drops already near vanilla's cap of 30), so it
 * stands apart by toughness (+5 a set), knockback resistance and a share of damage resisted.
 */
public enum ArmorClass {
    CLOTH, LEATHER, CHAIN, SCALE, PLATE, HEAVY;

    public static final String TAG_PREFIX = "class:";

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String tag() {
        return TAG_PREFIX + id();
    }

    /** Worn as the 3D plate model (scale, plate, heavy plate); the light classes are worn close, on vanilla's shape. */
    public boolean plated() {
        return this == SCALE || this == PLATE || this == HEAVY;
    }

    public static ArmorClass byId(String id) {
        for (ArmorClass c : values()) if (c.id().equals(id)) return c;
        return null;
    }

    /** The class a base declares, or null (weapons, tools, trinkets, or an armour base a pack left unclassed). */
    public static ArmorClass of(ArtifactBase base) {
        if (base == null) return null;
        for (String t : base.tags()) if (t.startsWith(TAG_PREFIX)) return byId(t.substring(TAG_PREFIX.length()));
        return null;
    }
}
