package com.jams.relicforge.core.research;

import java.util.Locale;
import java.util.Map;

/**
 * Research (rf398): a title quirk the artifact language can't say.
 * <ul>
 *   <li>{@code attitude}: creatures of {@code mob} (an id or #tag) {@code ignore}, {@code fear}, {@code follow} or
 *       {@code resent} you (resent: they go for you first); also the words {@code @bearer} (relic bearers), {@code @blight}
 *       (the Blight's creatures) and {@code @animal};</li>
 *   <li>{@code trade}: villagers of {@code profession} (or "*") sell to you at {@code share} more or less (-0.1 = 10%
 *       cheaper);</li>
 *   <li>{@code trace}: you leave something behind as you go: {@code particle} (an id) every so often, when
 *       {@code when} ("sprint", "walk", "always", "night");</li>
 *   <li>{@code habit}: a small tick: {@code sound} played near you when {@code when} ("jukebox": near a playing jukebox,
 *       "rain", "night", "hurt");</li>
 *   <li>{@code notice}: the Ledger's Hunted risk and Facsimiles' curiosity notice you {@code share} more or less (0.25 =
 *       from a quarter further);</li>
 *   <li>rf401 {@code effect}: a mob {@code effect} (at {@code amplifier}) kept on you while {@code when} holds;</li>
 *   <li>rf401 {@code find}: now and then (about once every {@code every} minutes) you find an {@code item} on you;</li>
 *   <li>rf401 {@code xp}: experience you pick up is worth {@code share} more or less.</li>
 * </ul>
 * {@code when} words: always, walk, sprint, night, day, fight, low, edge, falling, rain, water, dark, sneak, hurt, land.
 */
public record Oddity(Type type, String mob, String attitude, String profession, double share, String particle, String sound,
                     String when, String effect, int amplifier, String item, double every) {
    public enum Type {
        ATTITUDE, TRADE, TRACE, HABIT, NOTICE, EFFECT, FIND, XP;

        public static Type byId(String id) {
            for (Type t : values()) if (t.name().toLowerCase(Locale.ROOT).equals(id)) return t;
            return null;
        }
    }

    public static final java.util.Set<String> ATTITUDES = java.util.Set.of("ignore", "fear", "follow", "resent");

    public static Oddity read(Map<String, Object> m) {
        Type t = Type.byId(str(m, "type"));
        if (t == null) throw new IllegalArgumentException("unknown oddity type \"" + m.get("type") + "\"");
        String attitude = str(m, "attitude");
        if (t == Type.ATTITUDE && !ATTITUDES.contains(attitude)) throw new IllegalArgumentException("unknown attitude \"" + attitude + "\"");
        if (t == Type.ATTITUDE && str(m, "mob").isEmpty()) throw new IllegalArgumentException("an attitude needs a \"mob\"");
        double share = m.get("share") instanceof Number n ? n.doubleValue() : 0;
        if (t == Type.EFFECT && str(m, "effect").isEmpty()) throw new IllegalArgumentException("an effect oddity needs an \"effect\"");
        if (t == Type.FIND && str(m, "item").isEmpty()) throw new IllegalArgumentException("a find oddity needs an \"item\"");
        int amp = m.get("amplifier") instanceof Number n ? n.intValue() : 0;
        double every = m.get("every") instanceof Number n ? n.doubleValue() : 20;
        return new Oddity(t, str(m, "mob"), attitude, str(m, "profession"), share, str(m, "particle"), str(m, "sound"), str(m, "when"),
                str(m, "effect"), amp, str(m, "item"), every);
    }

    private static String str(Map<String, Object> m, String k) {
        return m.get(k) instanceof String s ? s : "";
    }
}
