package com.jams.relicforge.core.arcana;

import com.jams.relicforge.core.compose.EffectSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The 22 Major Arcana (rf456): the cards only a Mythic Arcana deck can hold, made from Hegemon Kernel shards, each
 * once per deck. A major doesn't count towards the hand's combo; when the hand plays it fires its own
 * effect, world-sized, at the hand's multiplier. Three bend the rules instead of (or as well as) hitting:
 * the Fool counts as a joker, the Magician plays the hand's minors twice, the Wheel deals a fresh hand.
 *
 * <p>Effects are written in the composed effect language (core.compose.Primitives) and land on what the
 * cast aims at (target), where it aims (areas, wells) or on you ("self", "allies").
 */
public final class MajorArcana {
    private MajorArcana() {}

    /** What a major does besides its effects. */
    public enum Rule {
        NONE, FOOL, MAGICIAN, WHEEL
    }

    public record Major(String id, String numeral, Rule rule, List<EffectSpec> effects) {
        public Major {
            effects = List.copyOf(effects);
        }
    }

    private static final Map<String, Major> ALL = new LinkedHashMap<>();

    private static void add(String id, String numeral, Rule rule, EffectSpec... effects) {
        ALL.put(id, new Major(id, numeral, rule, List.of(effects)));
    }

    private static EffectSpec fx(String type, Object... kv) {
        return EffectSpec.of(type, kv);
    }

    private static EffectSpec area(double radius, EffectSpec... effects) {
        return EffectSpec.of("area", "radius", radius, "effects", List.of(effects));
    }

    static {
        add("fool", "0", Rule.FOOL, fx("teleport", "to", "point"));
        add("magician", "I", Rule.MAGICIAN, fx("restore", "resource", "mana", "share", 0.25));
        add("high_priestess", "II", Rule.NONE, fx("reveal", "what", "monsters", "radius", 32, "seconds", 20, "target", "self"),
                area(12, fx("mark", "seconds", 8)));
        add("empress", "III", Rule.NONE, fx("heal", "share", 1.0, "target", "allies"),
                fx("mend", "share", 1.0, "seconds", 8, "target", "allies"));
        add("emperor", "IV", Rule.NONE, fx("ward", "share", 1.5, "seconds", 20, "target", "allies"),
                fx("mob_effect", "effect", "minecraft:resistance", "seconds", 15, "amplifier", 1, "target", "allies"));
        add("hierophant", "V", Rule.NONE, fx("cleanse", "target", "allies"), area(8, fx("pacify", "seconds", 10)));
        add("lovers", "VI", Rule.NONE, area(6, fx("puppet", "seconds", 8)));
        add("chariot", "VII", Rule.NONE, fx("mob_effect", "effect", "minecraft:speed", "seconds", 15, "amplifier", 2, "target", "self"),
                EffectSpec.of("area", "radius", 4.0, "target", "self", "effects",
                        List.of(fx("damage", "share", 0.8), fx("knockback", "strength", 2.0))));
        add("strength", "VIII", Rule.NONE, fx("mob_effect", "effect", "minecraft:strength", "seconds", 20, "amplifier", 1, "target", "self"));
        add("hermit", "IX", Rule.NONE, fx("mob_effect", "effect", "minecraft:invisibility", "seconds", 20, "amplifier", 0, "target", "self"),
                fx("mob_effect", "effect", "minecraft:night_vision", "seconds", 30, "amplifier", 0, "target", "self"));
        add("wheel_of_fortune", "X", Rule.WHEEL, fx("restore", "resource", "stamina", "share", 0.3));
        add("justice", "XI", Rule.NONE, area(8, fx("damage", "share", 1.2), fx("vulnerable", "seconds", 8, "amplifier", 1)));
        add("hanged_man", "XII", Rule.NONE, area(8, fx("time_slow", "seconds", 8), fx("root", "seconds", 3)));
        add("death", "XIII", Rule.NONE, fx("damage", "share", 3.0),
                area(4, fx("mob_effect", "effect", "minecraft:wither", "seconds", 8, "amplifier", 1)));
        add("temperance", "XIV", Rule.NONE, fx("restore", "resource", "mana", "share", 1.0),
                fx("restore", "resource", "stamina", "share", 1.0));
        add("devil", "XV", Rule.NONE, area(8, fx("mob_effect", "effect", "minecraft:weakness", "seconds", 10, "amplifier", 1),
                fx("fear", "seconds", 4)), fx("heal", "share", 0.5, "target", "self"));
        add("tower", "XVI", Rule.NONE, fx("summon", "entity", "minecraft:lightning_bolt", "count", 3, "target", "point"),
                area(5, fx("damage", "share", 1.5), fx("knockback", "strength", 1.5)),
                fx("weather", "to", "thunder", "seconds", 60, "target", "self"));
        add("star", "XVII", Rule.NONE, fx("heal", "share", 1.5, "target", "allies"),
                fx("mob_effect", "effect", "minecraft:regeneration", "seconds", 15, "amplifier", 1, "target", "allies"),
                fx("flare", "seconds", 30));
        add("moon", "XVIII", Rule.NONE, fx("time", "to", "midnight", "seconds", 60, "target", "self"),
                area(12, fx("mob_effect", "effect", "minecraft:blindness", "seconds", 8, "amplifier", 0), fx("confuse", "seconds", 4)));
        add("sun", "XIX", Rule.NONE, fx("time", "to", "noon", "seconds", 60, "target", "self"),
                fx("weather", "to", "clear", "seconds", 120, "target", "self"),
                area(10, fx("ignite", "seconds", 5)), fx("heal", "share", 1.0, "target", "allies"));
        add("judgement", "XX", Rule.NONE, fx("revive", "radius", 12, "window", 60, "health", 0.5),
                area(8, fx("damage", "share", 1.0), fx("stun", "seconds", 1.5)));
        add("world", "XXI", Rule.NONE, fx("gravity_well", "radius", 10, "seconds", 4, "strength", 1.5),
                area(6, fx("damage", "share", 1.5)));
    }

    /** All 22, in order (the Fool first). */
    public static List<Major> all() {
        return new ArrayList<>(ALL.values());
    }

    public static List<String> ids() {
        return new ArrayList<>(ALL.keySet());
    }

    public static Optional<Major> get(String id) {
        return Optional.ofNullable(ALL.get(id));
    }

    public static Rule rule(Card card) {
        return card.isMajor() ? get(card.major()).map(Major::rule).orElse(Rule.NONE) : Rule.NONE;
    }
}
