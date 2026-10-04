package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.data.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What something left behind for a necromancer: enough to raise a Facsimile that imitates it.
 *
 * @param source  the creature's entity type id ("minecraft:zombie", "relicforge:facsimile")
 * @param name    what to call it ("Zombie"); a thrall is "Facsimile of a Zombie"
 * @param health  its max health
 * @param attack  its attack damage (2 for something that doesn't fight)
 * @param width   its hitbox width, blocks
 * @param height  its hitbox height, blocks
 * @param habitat land, air (it flew) or sea (it swam)
 * @param body    a Facsimile's own body (BodyGenome JSON), "" for anything else: the thrall then grows
 *                a body of its own sized to the original ({@link ThrallBodies})
 * @param seed    stable identity: the same remains always grow the same body
 */
public record Remains(String source, String name, double health, double attack, double width, double height, String habitat,
                      String body, long seed) {

    public static final String LAND = "land", AIR = "air", SEA = "sea";

    public Remains {
        source = source == null ? "" : source;
        name = name == null ? "" : name;
        health = Math.max(1, health);
        attack = Math.max(0, attack);
        width = Math.max(0.2, width);
        height = Math.max(0.2, height);
        if (!AIR.equals(habitat) && !SEA.equals(habitat)) habitat = LAND;
        body = body == null ? "" : body;
    }

    public boolean facsimile() {
        return !body.isEmpty();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", source);
        m.put("name", name);
        m.put("health", health);
        m.put("attack", attack);
        m.put("width", width);
        m.put("height", height);
        m.put("habitat", habitat);
        if (!body.isEmpty()) m.put("body", body);
        m.put("seed", Long.toString(seed));
        return m;
    }

    public static Remains fromMap(Map<?, ?> m) {
        long seed;
        try {
            seed = Long.parseLong(str(m, "seed", "0"));
        } catch (NumberFormatException e) {
            seed = 0;
        }
        return new Remains(str(m, "source", ""), str(m, "name", ""), num(m, "health", 20), num(m, "attack", 2), num(m, "width", 0.6),
                num(m, "height", 1.8), str(m, "habitat", LAND), str(m, "body", ""), seed);
    }

    public String toJson() {
        return Json.write(toMap());
    }

    private static String str(Map<?, ?> m, String k, String fallback) {
        return m.get(k) instanceof String s ? s : fallback;
    }

    private static double num(Map<?, ?> m, String k, double fallback) {
        return m.get(k) instanceof Number n ? n.doubleValue() : fallback;
    }
}
