package com.jams.relicforge.core.seal;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One thing sealed into a talisman (cornerstone 26): what kind of thing, what it was exactly, its name to show, how
 * much of the seal's strength it takes, and whatever the world needs to let it out as it went in. Kept in a Seals
 * relic's case (SealCase) or on a talisman item, as JSON. Immutable.
 *
 * @param kind    one of {@link #KINDS}
 * @param what    an entity type id, a fluid id, or (for a block) its state as SNBT
 * @param name    its name (a lang key text or a literal one, core.ui.panel.Txt)
 * @param weight  how much seal strength it takes
 * @param nbt     an entity's saved data as SNBT, for a projectile, a cast or a creature; empty otherwise
 * @param power   a boss's sealed power: the harm it does when let out
 * @param look    the sealing relic's seed, rarity and elements, so letting it out looks like the relic that sealed it
 */
public record Sealed(String kind, String what, Map<String, Object> name, int weight, String nbt, double power, long look, int rarity,
                     List<String> elements) {
    public static final String PROJECTILE = "projectile", CAST = "cast", BLOCK = "block", FLUID = "fluid", CREATURE = "creature",
            LIGHTNING = "lightning", BOSS = "boss";
    public static final List<String> KINDS = List.of(PROJECTILE, CAST, BLOCK, FLUID, CREATURE, LIGHTNING, BOSS);

    public Sealed {
        name = Map.copyOf(name);
        elements = List.copyOf(elements);
    }

    /** How much strength a thing of {@code kind} takes; a creature by its health (one a ten, at least one). */
    public static int weightOf(String kind, double maxHealth) {
        return switch (kind) {
            case PROJECTILE, BLOCK -> 1;
            case CAST, FLUID -> 2;
            case LIGHTNING -> 3;
            case BOSS -> 5;
            default -> Math.max(1, (int) Math.ceil(maxHealth / 10));
        };
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("what", what);
        m.put("name", name);
        m.put("weight", (double) weight);
        m.put("nbt", nbt);
        m.put("power", power);
        m.put("look", Long.toString(look));
        m.put("rarity", (double) rarity);
        m.put("elements", new ArrayList<>(elements));
        return m;
    }

    public String toJson() {
        return Json.write(toMap());
    }

    @SuppressWarnings("unchecked")
    public static Sealed fromMap(Map<?, ?> m) {
        String kind = String.valueOf(m.get("kind"));
        if (!KINDS.contains(kind)) return null;
        Map<String, Object> name = m.get("name") instanceof Map<?, ?> n ? (Map<String, Object>) n : Map.of("s", String.valueOf(m.get("what")));
        long look;
        try {
            look = Long.parseLong(String.valueOf(m.get("look")));
        } catch (NumberFormatException e) {
            look = 0;
        }
        List<String> elements = new ArrayList<>();
        if (m.get("elements") instanceof List<?> l) for (Object o : l) elements.add(String.valueOf(o));
        return new Sealed(kind, String.valueOf(m.get("what")), name, (int) num(m.get("weight")), m.get("nbt") == null ? "" : String.valueOf(m.get("nbt")),
                num(m.get("power")), look, (int) num(m.get("rarity")), elements);
    }

    public static Sealed fromJson(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return fromMap(Json.parseObject(text));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }
}
