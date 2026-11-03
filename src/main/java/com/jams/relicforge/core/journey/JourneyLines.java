package com.jams.relicforge.core.journey;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The kinds of line a player's journey file holds. Every line carries {@code t} (its kind), {@code at} (wall-clock
 * epoch millis) and {@code on} (the player's total seconds online so far, across every session): "active hours" in the
 * report are {@code on}.
 * <ul>
 *   <li>{@code join}: a session starts ({@code lvl} Assimilation level, {@code dim} where they are).</li>
 *   <li>{@code leave}: a session ends ({@code lvl}, {@code dim}, {@code s} the session's seconds).</li>
 *   <li>{@code dim}: time spent in one dimension, written when they leave it ({@code dim}, {@code s}).</li>
 *   <li>{@code death}: {@code cause} (the damage type), {@code by} (the killer's entity type, if any), {@code dim}, {@code lvl}.</li>
 *   <li>{@code step}: a first touch ({@code id}, a {@link JourneySteps} id; {@code pre} when it happened before the log
 *   was on and was filled in from an advancement, so its {@code on} says nothing about when).</li>
 * </ul>
 */
public final class JourneyLines {
    private JourneyLines() {}

    public static final String JOIN = "join", LEAVE = "leave", DIM = "dim", DEATH = "death", STEP = "step";

    private static Map<String, Object> base(String t, long at, long on) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", t);
        m.put("at", at);
        m.put("on", on);
        return m;
    }

    public static String join(long at, long on, int lvl, String dim) {
        Map<String, Object> m = base(JOIN, at, on);
        m.put("lvl", lvl);
        m.put("dim", dim);
        return JourneyJson.write(m);
    }

    public static String leave(long at, long on, int lvl, String dim, long sessionSeconds) {
        Map<String, Object> m = base(LEAVE, at, on);
        m.put("lvl", lvl);
        m.put("dim", dim);
        m.put("s", sessionSeconds);
        return JourneyJson.write(m);
    }

    public static String dim(long at, long on, String dim, long seconds) {
        Map<String, Object> m = base(DIM, at, on);
        m.put("dim", dim);
        m.put("s", seconds);
        return JourneyJson.write(m);
    }

    public static String death(long at, long on, String cause, String by, String dim, int lvl) {
        Map<String, Object> m = base(DEATH, at, on);
        m.put("cause", cause);
        if (by != null && !by.isEmpty()) m.put("by", by);
        m.put("dim", dim);
        m.put("lvl", lvl);
        return JourneyJson.write(m);
    }

    public static String step(long at, long on, String id, boolean pre) {
        Map<String, Object> m = base(STEP, at, on);
        m.put("id", id);
        if (pre) m.put("pre", true);
        return JourneyJson.write(m);
    }
}
