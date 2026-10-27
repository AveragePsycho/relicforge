package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The look of a rule going off (rf256): a smiting hit flashes holy, an ambush is a cut out of shadow, a nocturne
 * cast glows like the moon. It is read from the rule itself, its conditions first and then what it does, so a
 * datapack's rule gets a fitting flash with no Java: a rule asking for undead targets is holy, one asking for the
 * Nether is infernal, one that ignites burns. NONE is the generic proc.
 */
public enum ProcTheme {
    NONE, HOLY, SHADOW, GIANT, FIRE, FROST, TIDE, BLOOD, HUNT, FARSIGHT, POINT_BLANK, SKY, MOON, SUN, STORM, GLOOM, DEEP,
    INFERNO, VOID, WILDS, RUNE, CRATER, STAGGER, MANA, LIFE;

    public static ProcTheme of(int ordinal) {
        ProcTheme[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
    }

    /**
     * The theme of {@code rule}: one an action names ({@code "cue": "frost"}, rf261), else from the first condition that
     * has one, else from its first action that has one.
     */
    public static ProcTheme of(MotifRule rule) {
        ProcTheme named = named(rule.actions());
        if (named != NONE) return named;
        ProcTheme t = ofConditions(rule.conditions());
        return t != NONE ? t : ofActions(rule.actions());
    }

    /** rf261: a theme a datapack names ({@code "cue": "frost"}), or null for a word that isn't one (NONE is never named). */
    public static ProcTheme named(String word) {
        if (word == null || word.isEmpty()) return null;
        for (ProcTheme t : values()) if (t != NONE && t.name().toLowerCase(Locale.ROOT).equals(word)) return t;
        return null;
    }

    /** rf261: every theme data may name. */
    public static List<String> names() {
        return java.util.Arrays.stream(values()).filter(t -> t != NONE).map(t -> t.name().toLowerCase(Locale.ROOT)).toList();
    }

    /** rf261: the first theme an action names with "cue", or NONE. */
    public static ProcTheme named(List<EffectSpec> actions) {
        for (EffectSpec a : actions) {
            ProcTheme t = a.params().get("cue") instanceof String s ? named(s) : null;
            if (t != null) return t;
        }
        return NONE;
    }

    /** rf261: why an effect's "cue" can't be used, or null (none is fine). */
    public static String cueProblem(EffectSpec e) {
        Object v = e.params().get("cue");
        if (v == null) return null;
        return v instanceof String s && named(s) != null ? null : "unknown \"cue\" " + v + " (one of " + names() + ")";
    }

    /** The theme of a set of rule conditions (in their order), NONE when none of them says anything about the look. */
    public static ProcTheme ofConditions(Map<String, Object> conditions) {
        for (Map.Entry<String, Object> c : conditions.entrySet()) {
            ProcTheme t = condition(c.getKey(), c.getValue());
            if (t != NONE) return t;
        }
        return NONE;
    }

    /** The theme of what a rule does, NONE for actions with no look of their own. */
    public static ProcTheme ofActions(List<EffectSpec> actions) {
        for (EffectSpec a : actions) {
            ProcTheme t = switch (a.type()) {
                case "ignite" -> FIRE;
                case "stun", "knockback", "launch", "fear" -> STAGGER;
                case "freeze", "time_slow" -> FROST;
                case "heal", "mend" -> LIFE;
                case "refund", "restore" -> MANA;
                case "drain", "self_damage" -> BLOOD;
                case "add_stacks", "consume_stacks", "mark", "vulnerable", "shred" -> RUNE;
                default -> NONE;
            };
            if (t != NONE) return t;
        }
        return NONE;
    }

    /**
     * rf442: a gear rule's look when neither its conditions nor its actions give one (ArtifactRules): the sigils' poisons
     * fester, their extra damage hunts, a relic cast through them is mana, a step through space is the void. Only gear
     * reads these, so a relic motif's bare damage keeps the plain flash.
     */
    public static ProcTheme ofGear(List<EffectSpec> actions) {
        for (EffectSpec a : actions) {
            ProcTheme t = switch (a.type()) {
                case "mob_effect" -> a.params().getOrDefault("effect", "") instanceof String id
                        && (id.contains("poison") || id.contains("wither")) ? GLOOM : RUNE;
                case "damage" -> HUNT;
                case "cast_relic" -> MANA;
                case "teleport" -> VOID;
                case "summon" -> WILDS;
                default -> NONE;
            };
            if (t != NONE) return t;
        }
        return NONE;
    }

    private static ProcTheme condition(String key, Object value) {
        return switch (key) {
            case "target" -> words(value, ProcTheme::target);
            case "self" -> words(value, ProcTheme::self);
            case "world" -> words(value, ProcTheme::world);
            case "target_effect" -> HUNT;
            case "target_health_below", "health_below" -> BLOOD;
            case "target_health_above", "health_above" -> LIFE;
            case "target_stacks", "self_effect", "resource_above", "resource_below" -> RUNE;
            case "distance_above" -> FARSIGHT;
            case "distance_below" -> POINT_BLANK;
            case "light_below" -> GLOOM;
            case "light_above" -> SUN;
            case "y_below" -> DEEP;
            case "y_above" -> SKY;
            case "dimension" -> words(value, ProcTheme::dimension);
            case "biome" -> words(value, ProcTheme::biome);
            default -> NONE;
        };
    }

    private static ProcTheme words(Object value, java.util.function.Function<String, ProcTheme> each) {
        for (String w : Conditions.plain(value)) {
            ProcTheme t = each.apply(w.toLowerCase(Locale.ROOT));
            if (t != NONE) return t;
        }
        return NONE;
    }

    private static ProcTheme target(String w) {
        return switch (w) {
            case "undead" -> HOLY;
            case "behind", "unaware", "invisible" -> SHADOW;
            case "boss", "large", "golem" -> GIANT;
            case "burning", "in_lava" -> FIRE;
            case "frozen" -> FROST;
            case "wet", "in_water", "underwater", "aquatic" -> TIDE;
            case "full_health" -> BLOOD;
            case "airborne", "gliding", "flying" -> SKY;
            default -> HUNT;
        };
    }

    private static ProcTheme self(String w) {
        return switch (w) {
            case "airborne", "gliding", "sprinting" -> SKY;
            case "in_water", "underwater", "wet" -> TIDE;
            case "burning", "in_lava" -> FIRE;
            case "frozen" -> FROST;
            case "sneaking", "invisible" -> SHADOW;
            case "full_health" -> LIFE;
            case "suited" -> FIRE;
            case "in_transit" -> VOID;
            default -> NONE;
        };
    }

    private static ProcTheme world(String w) {
        return switch (w) {
            case "night", "dusk", "full_moon", "new_moon" -> MOON;
            case "day", "dawn", "clear", "open_sky" -> SUN;
            case "rain", "snow", "thunder" -> STORM;
            case "underground" -> DEEP;
            case "plant" -> INFERNO;
            default -> NONE;
        };
    }

    private static ProcTheme dimension(String w) {
        if (w.contains("nether")) return INFERNO;
        if (w.contains("end") || w.contains("void")) return VOID;
        return RUNE;
    }

    private static ProcTheme biome(String w) {
        if (w.contains("desert") || w.contains("badlands") || w.contains("savanna") || w.contains("dune")) return SUN;
        if (w.contains("snow") || w.contains("frozen") || w.contains("ice") || w.contains("taiga") || w.contains("tundra")) return FROST;
        if (w.contains("ocean") || w.contains("river") || w.contains("swamp") || w.contains("beach")) return TIDE;
        if (w.contains("nether") || w.contains("basalt") || w.contains("crimson") || w.contains("warped")) return INFERNO;
        if (w.contains("end")) return VOID;
        if (w.contains("cave") || w.contains("deep")) return DEEP;
        return WILDS;
    }

    /** The look of a reactive trigger's flash beyond its happening's own: its conditions, or a big landing's crater. */
    public static ProcTheme ofTrigger(String event, Map<String, Object> conditions, double fall, double defaultFall) {
        return ofTrigger(event, conditions, fall, defaultFall, "");
    }

    /** rf261: the same, with a theme the trigger's settings name ({@code "cue"}) taking precedence. */
    public static ProcTheme ofTrigger(String event, Map<String, Object> conditions, double fall, double defaultFall, String cue) {
        ProcTheme named = named(cue);
        if (named != null) return named;
        ProcTheme t = ofConditions(conditions);
        if (t != NONE) return t;
        return event.equals("landing") && fall > defaultFall + 1e-6 ? CRATER : NONE;
    }
}
