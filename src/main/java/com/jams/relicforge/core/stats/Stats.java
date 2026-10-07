package com.jams.relicforge.core.stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The derived stats, by id. Each is (or maps onto) a registered attribute, so gear, effects and
 * other mods change them with ordinary attribute modifiers, and gear rolls them as affixes.
 *
 * <p>Kinds: {@link Kind#SHARE} values are fractions shown as percentages (0.1 = 10%), some with a
 * soft cap; {@link Kind#FLAT} are plain numbers; {@link Kind#MULTIPLIER} are +x% on an existing
 * (vanilla or mod) attribute's base value.
 */
public final class Stats {
    private Stats() {}

    public enum Kind { SHARE, FLAT, MULTIPLIER }

    /**
     * @param id      registry and translation id
     * @param kind    how it reads
     * @param cap     soft cap for shares (0 for none): effective = cap x (1 - e^(-raw/cap))
     * @param base    value with nothing behind it (crit damage starts at +50%)
     * @param vanilla for MULTIPLIER/FLAT stats on existing attributes, which one ("" for our own)
     */
    public record Def(String id, Kind kind, double cap, double base, String vanilla) {}

    // Offence.
    public static final String CRIT_CHANCE = "crit_chance";
    public static final String CRIT_DAMAGE = "crit_damage";
    public static final String ELEMENT_POWER = "element_power";
    public static final String PHYSICAL_POWER = "physical_power";
    public static final String ARMOR_PEN = "armor_pen";
    public static final String MELEE_DAMAGE = "melee_damage";
    public static final String ATTACK_SPEED = "attack_speed";
    // Recovery.
    public static final String COOLDOWN_RECOVERY = "cooldown_recovery";
    public static final String REACTIVE_RECOVERY = "reactive_recovery";
    public static final String BOON_EFFICIENCY = "boon_efficiency";
    public static final String HEALING_POWER = "healing_power";
    public static final String HEALTH_REGEN = "health_regen";
    public static final String MAX_MANA = "max_mana";
    public static final String MANA_REGEN = "mana_regen";
    public static final String MAX_STAMINA = "max_stamina";
    public static final String STAMINA_REGEN = "stamina_regen";
    // Defence and movement.
    public static final String TOUGHNESS = "toughness";
    public static final String STATUS_RESIST = "status_resist";
    public static final String RESISTANCE = "resistance";
    public static final String ARMOR = "armor";
    public static final String KNOCKBACK_RES = "knockback_res";
    public static final String MOVE_SPEED = "move_speed";

    /** The elements with their own power and resistance stats ("fire_power", "fire_resistance"). */
    public static final List<String> ELEMENTS = List.of("water", "fire", "ice", "earth", "corrosive", "force", "psychic",
            "lightning", "blood", "void", "spatial", "necrotic", "verdant");

    public static String power(String element) {
        return element + "_power";
    }

    public static String resistance(String element) {
        return element + "_resistance";
    }

    private static final List<Def> DEFS;
    static {
        List<Def> d = new ArrayList<>(List.of(
                new Def(CRIT_CHANCE, Kind.SHARE, 0.6, 0, ""),
                new Def(CRIT_DAMAGE, Kind.SHARE, 0, 0.5, ""),
                new Def(ELEMENT_POWER, Kind.SHARE, 0, 0, ""),
                new Def(PHYSICAL_POWER, Kind.SHARE, 0, 0, ""),
                new Def(ARMOR_PEN, Kind.SHARE, 0.6, 0, ""),
                new Def(MELEE_DAMAGE, Kind.MULTIPLIER, 0, 0, "minecraft:generic.attack_damage"),
                new Def(ATTACK_SPEED, Kind.MULTIPLIER, 0, 0, "minecraft:generic.attack_speed"),
                new Def(COOLDOWN_RECOVERY, Kind.SHARE, 0.4, 0, ""),
                new Def(REACTIVE_RECOVERY, Kind.SHARE, 0.4, 0, ""),
                new Def(BOON_EFFICIENCY, Kind.SHARE, 0.5, 0, ""),
                new Def(HEALING_POWER, Kind.SHARE, 0, 0, ""),
                new Def(HEALTH_REGEN, Kind.FLAT, 0, 0, ""),
                new Def(MAX_MANA, Kind.FLAT, 0, 0, "relicforge:max_mana"),
                new Def(MANA_REGEN, Kind.MULTIPLIER, 0, 0, "relicforge:mana_regen"),
                new Def(MAX_STAMINA, Kind.FLAT, 0, 0, "relicforge:max_stamina"),
                new Def(STAMINA_REGEN, Kind.MULTIPLIER, 0, 0, "relicforge:stamina_regen"),
                new Def(TOUGHNESS, Kind.MULTIPLIER, 0, 0, "relicforge:variant_density"),
                new Def(STATUS_RESIST, Kind.SHARE, 0.75, 0, ""),
                new Def(RESISTANCE, Kind.SHARE, 0.75, 0, ""),
                new Def(ARMOR, Kind.FLAT, 0, 0, "minecraft:generic.armor"),
                new Def(KNOCKBACK_RES, Kind.FLAT, 0, 0, "minecraft:generic.knockback_resistance"),
                new Def(MOVE_SPEED, Kind.MULTIPLIER, 0, 0, "minecraft:generic.movement_speed")));
        for (String e : ELEMENTS) d.add(new Def(power(e), Kind.SHARE, 0, 0, ""));
        for (String e : ELEMENTS) d.add(new Def(resistance(e), Kind.SHARE, 0, 0, ""));
        DEFS = Collections.unmodifiableList(d);
    }

    public static List<Def> all() {
        return DEFS;
    }

    public static Def def(String id) {
        for (Def d : DEFS) if (d.id().equals(id)) return d;
        return new Def(id, Kind.SHARE, 0, 0, "");
    }

    /** Our own attributes (registered by the mod); the rest change existing ones. */
    public static List<Def> own() {
        return DEFS.stream().filter(d -> d.vanilla().isEmpty()).toList();
    }

    /** A share stat after its soft cap; anything else as it is. */
    public static double effective(String id, double raw) {
        Def d = def(id);
        if (d.kind() != Kind.SHARE || d.cap() <= 0) return raw;
        if (raw <= 0) return raw;
        return d.cap() * (1 - Math.exp(-raw / d.cap()));
    }

    /** Effective value of a stat in a map of raw values (absent = its base). */
    public static double get(Map<String, Double> values, String id) {
        return effective(id, values.getOrDefault(id, def(id).base()));
    }

    /** Resistance to one element: general plus its own, under the general cap. */
    public static double resistanceTo(Map<String, Double> values, String element) {
        double raw = values.getOrDefault(RESISTANCE, 0.0) + (element.isEmpty() ? 0 : values.getOrDefault(resistance(element), 0.0));
        return effective(RESISTANCE, raw);
    }

    /** Power with one element: general plus its own. */
    public static double powerWith(Map<String, Double> values, String element) {
        return values.getOrDefault(ELEMENT_POWER, 0.0) + (element.isEmpty() ? 0 : values.getOrDefault(power(element), 0.0));
    }
}
