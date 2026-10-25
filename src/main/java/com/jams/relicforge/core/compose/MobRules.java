package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mob control and shapes (rf223; runtime in effect.Allegiance and effect.Guises), beside fear, confusion and puppets:
 * <ul>
 *   <li>{@code taunt} [seconds]: the creature hit turns on you and won't be drawn off for seconds (wrap it in
 *   {@code area} for a war cry);</li>
 *   <li>{@code pacify} [seconds]: the creature hit won't go after you or your allies for seconds;</li>
 *   <li>{@code tame} [chance]: a tameable creature hit (wolf, cat, parrot, horse, llama...) becomes yours for good;</li>
 *   <li>{@code shape} [entity, seconds, ignored_by]: you look like the creature named for seconds, and creatures of
 *   its kind (or those listed in ignored_by: ids or #tags) leave you be until you strike one of them.</li>
 * </ul>
 * None of them work on bosses; taunt, pacify and tame only on mobs, shape only on players.
 */
public final class MobRules {
    private MobRules() {}

    public static final double MAX_TAUNT_SECONDS = 30, MAX_PACIFY_SECONDS = 120, MAX_SHAPE_SECONDS = 600;
    /** How far a taunted creature will still come for you; past it, it lets go. */
    public static final double TAUNT_RANGE = 32;
    /** Creatures nobody can take the shape of (the dragon is many bodies at once). */
    public static final Set<String> NO_SHAPE = Set.of("minecraft:ender_dragon", "minecraft:player", "minecraft:giant");

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_./-]+");
    private static final Pattern ID_OR_TAG = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+|#?[a-z0-9_./-]+");

    /** "wolf" as "minecraft:wolf". */
    public static String full(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    /** Who leaves a shape be: its ignored_by list, or the shape's own kind. */
    public static List<String> ignoredBy(EffectSpec e) {
        List<String> words = Conditions.words(e.params().get("ignored_by"));
        if (!words.isEmpty()) return words.stream().map(w -> w.startsWith("#") ? "#" + full(w.substring(1)) : full(w)).toList();
        return List.of(full(e.str("entity", "minecraft:wolf")));
    }

    /** Whether a creature of {@code type} (in {@code tags}) leaves a shape be, by {@code ignoredBy}. */
    public static boolean ignores(List<String> ignoredBy, String type, List<String> tags) {
        for (String w : ignoredBy) {
            if (w.startsWith("#") ? tags.contains(w.substring(1)) : w.equals(type)) return true;
        }
        return false;
    }

    /** Why a mob effect can't be used, or null. */
    public static String problem(EffectSpec e) {
        String t = e.target();
        switch (e.type()) {
            case "taunt" -> {
                if (!t.equals("target")) return "taunt works on what the power hits (\"target\")";
                double s = e.num("seconds", 6);
                if (s <= 0 || s > MAX_TAUNT_SECONDS) return "taunt lasts 1 to " + (int) MAX_TAUNT_SECONDS + " seconds";
            }
            case "pacify" -> {
                if (!t.equals("target")) return "pacify works on what the power hits (\"target\")";
                double s = e.num("seconds", 30);
                if (s <= 0 || s > MAX_PACIFY_SECONDS) return "pacify lasts 1 to " + (int) MAX_PACIFY_SECONDS + " seconds";
            }
            case "tame" -> {
                if (!t.equals("target")) return "tame works on what the power hits (\"target\")";
                double c = e.num("chance", 1);
                if (c <= 0 || c > 1) return "tame's chance is above 0 and at most 1";
            }
            case "borrow" -> { // P7b: Car Keys
                if (!t.equals("target")) return "borrow works on what the power hits (\"target\")";
                double s = e.num("seconds", 60);
                if (s < 1 || s > 300) return "borrow lasts 1 to 300 seconds";
            }
            case "shape" -> {
                if (!t.equals("self")) return "shape is for you: give it \"target\": \"self\"";
                String id = e.str("entity", "");
                if (id.isEmpty() || !ID.matcher(id).matches()) return "shape needs an \"entity\" id, like minecraft:wolf";
                if (NO_SHAPE.contains(full(id))) return "nobody can take the shape of " + full(id);
                double s = e.num("seconds", 60);
                if (s <= 0 || s > MAX_SHAPE_SECONDS) return "shape lasts 1 to " + (int) MAX_SHAPE_SECONDS + " seconds";
                for (String w : Conditions.words(e.params().get("ignored_by"))) {
                    if (!ID_OR_TAG.matcher(w).matches()) return "shape's ignored_by can't read \"" + w + "\"";
                }
            }
            default -> {}
        }
        return null;
    }
}
