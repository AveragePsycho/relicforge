package com.jams.relicforge.core.prism;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Prism relic's light (cornerstone 28), kept on its stack: the sunlight it holds, the crystal lenses set into it, the
 * lens the light goes through, and the mode new prisms take. Immutable.
 *
 * @param light  sunlight held
 * @param lenses crystal lenses set in (each from one crystal, for good)
 * @param lens   the lens in use ({@link #CLEAR} or one set in)
 * @param mode   what a new prism does (PrismOptics.MODES)
 */
public record PrismLight(double light, Set<String> lenses, String lens, String mode) {
    /** No crystal: the light burns. HEAT sets alight, HEALING mends allies it passes (and sears the undead), BLINDING blinds. */
    public static final String CLEAR = "clear", HEAT = "heat", HEALING = "healing", BLINDING = "blinding";
    public static final List<String> LENSES = List.of(CLEAR, HEAT, HEALING, BLINDING);

    public static final PrismLight NEW = new PrismLight(0, Set.of(), CLEAR, PrismOptics.BEND);

    public PrismLight {
        lenses = Set.copyOf(lenses);
        if (!LENSES.contains(lens) || !lens.equals(CLEAR) && !lenses.contains(lens)) lens = CLEAR;
        if (!PrismOptics.MODES.contains(mode)) mode = PrismOptics.BEND;
        light = Math.max(0, light);
    }

    /** The crystal item (an item id) that sets each lens in. */
    public static String crystal(String lens) {
        return switch (lens) {
            case HEAT -> "minecraft:blaze_powder";
            case HEALING -> "minecraft:amethyst_shard";
            case BLINDING -> "minecraft:glowstone_dust";
            default -> "";
        };
    }

    public PrismLight soak(double amount, int capacity) {
        double next = Math.min(capacity, light + amount);
        return next == light ? this : new PrismLight(next, lenses, lens, mode);
    }

    /** With {@code amount} spent, or null if there isn't that much. */
    public PrismLight spend(double amount) {
        return light + 1e-9 < amount ? null : new PrismLight(light - amount, lenses, lens, mode);
    }

    public PrismLight withLens(String l) {
        return new PrismLight(light, lenses, l, mode);
    }

    public PrismLight setIn(String l) {
        if (l.equals(CLEAR) || !LENSES.contains(l)) return this;
        Set<String> s = new LinkedHashSet<>(lenses);
        s.add(l);
        return new PrismLight(light, s, l, mode);
    }

    public PrismLight withMode(String m) {
        return new PrismLight(light, lenses, lens, m);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("light", Math.round(light * 100) / 100.0);
        List<String> ls = new ArrayList<>(lenses);
        ls.sort(null);
        m.put("lenses", ls);
        m.put("lens", lens);
        m.put("mode", mode);
        return Json.write(m);
    }

    public static PrismLight fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Set<String> ls = new LinkedHashSet<>();
            if (m.get("lenses") instanceof List<?> l) for (Object o : l) if (LENSES.contains(String.valueOf(o))) ls.add(String.valueOf(o));
            double light = m.get("light") instanceof Number n ? n.doubleValue() : 0;
            return new PrismLight(light, ls, String.valueOf(m.getOrDefault("lens", CLEAR)), String.valueOf(m.getOrDefault("mode", PrismOptics.BEND)));
        } catch (RuntimeException e) {
            return NEW;
        }
    }
}
