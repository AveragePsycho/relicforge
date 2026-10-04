package com.jams.relicforge.core.rite;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A signature's complex effect (rf58): something bigger than stacks and numbers, such as folding a
 * piece of the world into a pocket you can step into (a {@link PocketRealmRite}) or raising what the
 * relic kills as Facsimile thralls (a {@link NecromancyRite}). It is composed with the signature by a
 * {@link RiteKind} and saved with it, so it never changes under the relic.
 *
 * <p>A rite is a kind, a trigger and a bag of parameters. The parameters mean whatever the kind says
 * they mean, so a new kind needs no new fields here, no new NBT layout and no new sync code: numbers
 * and strings round-trip as they are.
 *
 * @param kind    the {@link RiteKind} id ("" for none)
 * @param trigger when it acts: {@link #CAST}, {@link #KILL}, {@link #MARKED}, {@link #CONSUME}, {@link #HIT} or
 *                {@link #FATAL}
 * @param params  the kind's parameters: numbers (Double) and strings only
 */
public record Rite(String kind, String trigger, Map<String, Object> params) {

    /** Casting the relic performs the rite (its delivery is a rite delivery such as fold or raise_dead). */
    public static final String CAST = "cast";
    /** Something the relic kills sets it off. */
    public static final String KILL = "kill";
    /** Something that dies carrying this signature's full stacks sets it off (afflictions only). */
    public static final String MARKED = "marked";
    /** The signature's consume rule sets it off when it spends full stacks. */
    public static final String CONSUME = "consume";
    /** A relic hit sets it off by chance (param {@code chance}, default {@link #DEFAULT_HIT_CHANCE}). */
    public static final String HIT = "hit";
    /** A blow that would kill the bearer sets it off instead (the relic equipped, any role). */
    public static final String FATAL = "fatal";

    /** Every trigger a rite can have, in the order they're explained. */
    public static final java.util.List<String> TRIGGERS = java.util.List.of(CAST, KILL, MARKED, CONSUME, HIT, FATAL);
    /** A hit rite's chance when its kind rolls none. */
    public static final double DEFAULT_HIT_CHANCE = 0.15;

    public static final Rite NONE = new Rite("", "", Map.of());

    public Rite {
        kind = Objects.requireNonNullElse(kind, "");
        trigger = Objects.requireNonNullElse(trigger, "");
        Map<String, Object> clean = new LinkedHashMap<>();
        if (params != null) {
            for (Map.Entry<String, Object> e : params.entrySet()) {
                Object v = e.getValue();
                if (v instanceof Number n) clean.put(e.getKey(), n.doubleValue());
                else if (v instanceof String s) clean.put(e.getKey(), s);
                else if (v instanceof Boolean b) clean.put(e.getKey(), b ? 1.0 : 0.0);
            }
        }
        params = Collections.unmodifiableMap(clean);
    }

    /** Seconds between firings on anything but a cast (param {@code cooldown}; 0 for none). */
    public double cooldownSeconds() {
        return trigger.equals(CAST) ? 0 : Math.max(0, num("cooldown", 0));
    }

    public boolean none() {
        return kind.isEmpty();
    }

    public double num(String key, double fallback) {
        return params.get(key) instanceof Double d ? d : fallback;
    }

    public int integer(String key, int fallback) {
        return (int) Math.round(num(key, fallback));
    }

    public String str(String key, String fallback) {
        return params.get(key) instanceof String s ? s : fallback;
    }

    public boolean flag(String key) {
        return num(key, 0) != 0;
    }

    /** Identity string, for tests and debugging. */
    public String describe() {
        if (none()) return "";
        StringBuilder sb = new StringBuilder(kind).append('@').append(trigger);
        for (Map.Entry<String, Object> e : new java.util.TreeMap<>(params).entrySet()) sb.append(',').append(e.getKey()).append('=').append(e.getValue());
        return sb.toString();
    }

    /** A builder-ish helper for kinds: key, value, key, value... */
    public static Rite of(String kind, String trigger, Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return new Rite(kind, trigger, m);
    }
}
