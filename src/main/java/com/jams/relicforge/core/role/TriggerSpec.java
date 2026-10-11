package com.jams.relicforge.core.role;

import com.jams.relicforge.core.compose.Conditions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A trigger's settings (rf241): the optional {@code "settings"} block of a trigger's JSON, so a datapack trigger sets a
 * reactive relic off rather than loading and doing nothing. It names the happening it answers and narrows it with the
 * same {@code "if"} words rules use (core.compose.Conditions). Example, a relic that answers blows only at night:
 * <pre>
 * "settings": {
 *   "on": "struck",
 *   "if": {"world": "night", "chance": 0.5},
 *   "cooldown": 6
 * }
 * </pre>
 * In the {@code "if"}, "the target" is the creature the happening is about: who struck you (struck, block,
 * element_hit), what you hit (hit), what you killed (kill). Landing, low health, a sprint and a pulse have none.
 *
 * @param on         the happening, one of {@link Triggers#EVENTS} ("" for the trigger's own id, a built-in one)
 * @param aim        where it goes off, one of {@link #AIMS} ("" for the happening's usual aim)
 * @param numbers    cooldown (least seconds between firings), health (low_health's fraction), fall (landing's blocks),
 *                   every (seconds between an interval trigger's pulses)
 * @param conditions the {@code "if"}: rule conditions that must hold as well
 * @param unknown    fields this block has that aren't settings (a typo), for the load log
 * @param cue        rf257: the look of its flash (a core.visual.ProcTheme name), over what its conditions suggest; "" for none
 */
public record TriggerSpec(String on, String aim, Map<String, Object> numbers, Map<String, Object> conditions, List<String> unknown,
                          String cue) {

    public static final TriggerSpec NONE = new TriggerSpec("", "", Map.of(), Map.of(), List.of(), "");

    /** rf257: "nearest", the nearest foe in {@link Triggers#NEAREST_RANGE} blocks (nothing fires without one). */
    public static final List<String> AIMS = List.of("source", "self", "ahead", "victim", "nearest");
    public static final List<String> NUMBERS = List.of("cooldown", "health", "fall", "every");
    public static final List<String> FIELDS = List.of("on", "aim", "cooldown", "health", "fall", "every", "if", "cue");
    /** Rule conditions a trigger can't use: they count casts, stillness or stacks, which a trigger has none of. */
    public static final Set<String> NOT_IN_TRIGGERS = Set.of("every", "still_for", "stacks", "seconds", "cooldown", "target_stacks");
    public static final double MAX_COOLDOWN = 300, MIN_EVERY = 2, MAX_EVERY = 120, MAX_FALL = 64;

    public TriggerSpec {
        on = on == null ? "" : on;
        aim = aim == null ? "" : aim;
        numbers = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(numbers == null ? Map.of() : numbers));
        conditions = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(conditions == null ? Map.of() : conditions));
        unknown = List.copyOf(unknown == null ? List.of() : unknown);
        cue = cue == null ? "" : cue;
    }

    public TriggerSpec(String on, String aim, Map<String, Object> numbers, Map<String, Object> conditions, List<String> unknown) {
        this(on, aim, numbers, conditions, unknown, "");
    }

    /** rf257: the same trigger with its flash in a named look (core.visual.ProcTheme). */
    public TriggerSpec withCue(String cue) {
        return new TriggerSpec(on, aim, numbers, conditions, unknown, cue);
    }

    /** A trigger on {@code on}, aimed {@code aim}, with these numbers and conditions as name-value pairs. */
    public static TriggerSpec of(String on, String aim, Map<String, Object> conditions, Object... numbers) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < numbers.length; i += 2) m.put((String) numbers[i], numbers[i + 1]);
        return new TriggerSpec(on, aim, m, conditions, List.of());
    }

    public boolean isEmpty() {
        return equals(NONE);
    }

    public double num(String number, double fallback) {
        return numbers.get(number) instanceof Number n ? n.doubleValue() : fallback;
    }

    // --- JSON -------------------------------------------------------------------------------

    public static TriggerSpec read(Object v) {
        if (!(v instanceof Map<?, ?> m)) return NONE;
        List<String> unknown = new ArrayList<>();
        Map<String, Object> numbers = new LinkedHashMap<>();
        Map<String, Object> conditions = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!FIELDS.contains(k)) unknown.add(k);
            else if (NUMBERS.contains(k)) numbers.put(k, e.getValue());
            else if (k.equals("if")) {
                if (e.getValue() instanceof Map<?, ?> c) c.forEach((ck, cv) -> conditions.put(String.valueOf(ck), cv));
                else unknown.add("if (not a block)");
            }
        }
        return new TriggerSpec(m.get("on") instanceof String s ? s.toLowerCase(Locale.ROOT) : "",
                m.get("aim") instanceof String a ? a.toLowerCase(Locale.ROOT) : "", numbers, conditions, unknown,
                m.get("cue") instanceof String c ? c.toLowerCase(Locale.ROOT) : "");
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!on.isEmpty()) j.put("on", on);
        if (!aim.isEmpty()) j.put("aim", aim);
        for (String k : NUMBERS) if (numbers.containsKey(k)) j.put(k, numbers.get(k));
        if (!conditions.isEmpty()) j.put("if", new LinkedHashMap<>(conditions));
        if (!cue.isEmpty()) j.put("cue", cue);
        return j;
    }

    /** Why the trigger {@code id}'s settings can't be used, or null. */
    public static String problem(String id, TriggerSpec s) {
        if (s.isEmpty()) return null;
        if (!s.unknown().isEmpty()) return "unknown trigger \"settings\" field(s) " + s.unknown() + " (fields: " + FIELDS + ")";
        String event = s.on().isEmpty() ? id : s.on();
        if (!Triggers.EVENTS.contains(event)) {
            return s.on().isEmpty() ? "a new trigger needs \"on\": one of " + Triggers.EVENTS : "unknown \"on\" \"" + s.on() + "\" (one of " + Triggers.EVENTS + ")";
        }
        if (!s.aim().isEmpty() && !AIMS.contains(s.aim())) return "a trigger's \"aim\" is one of " + AIMS;
        if (!s.cue().isEmpty() && com.jams.relicforge.core.visual.ProcTheme.named(s.cue()) == null) {
            return "unknown trigger \"cue\" \"" + s.cue() + "\" (one of " + com.jams.relicforge.core.visual.ProcTheme.names() + ")";
        }
        for (Map.Entry<String, Object> e : s.numbers().entrySet()) {
            if (!(e.getValue() instanceof Number n)) return "a trigger's \"" + e.getKey() + "\" is a number";
            double v = n.doubleValue();
            String p = switch (e.getKey()) {
                case "cooldown" -> v < 0.5 || v > MAX_COOLDOWN ? "a trigger's cooldown is 0.5 to " + (int) MAX_COOLDOWN + " seconds" : null;
                case "health" -> !event.equals("low_health") ? "\"health\" is for low_health" : v <= 0 || v >= 1 ? "\"health\" is a fraction between 0 and 1" : null;
                case "fall" -> !event.equals("landing") ? "\"fall\" is for landing" : v < 1 || v > MAX_FALL ? "\"fall\" is 1 to " + (int) MAX_FALL + " blocks" : null;
                case "every" -> !event.equals("interval") ? "\"every\" is for interval" : v < MIN_EVERY || v > MAX_EVERY
                        ? "\"every\" is " + (int) MIN_EVERY + " to " + (int) MAX_EVERY + " seconds" : null;
                default -> null;
            };
            if (p != null) return p;
        }
        for (String k : s.conditions().keySet()) {
            if (NOT_IN_TRIGGERS.contains(k)) return "a trigger's \"if\" can't ask \"" + k + "\" (it counts casts, stillness or stacks)";
            if (Conditions.TARGET_KEYS.contains(k) && !Triggers.HAS_TARGET.contains(event)) {
                return "\"" + event + "\" has no creature for \"" + k + "\" to ask about";
            }
        }
        return Conditions.problem(s.conditions());
    }
}
