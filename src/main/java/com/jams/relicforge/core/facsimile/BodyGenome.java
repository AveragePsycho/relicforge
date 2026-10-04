package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which parts one Facsimile is made of. Stored by id on the entity (so a later datapack change
 * doesn't rebuild an existing body) and synced to clients as a short JSON string.
 *
 * @param segments how many torsos (centipedes and stacks have more than one)
 * @param armL     arm parts may differ left to right: one arm much bigger than the other
 * @param growths  extra bits, each on a socket of a torso (by index) or the head (segment -1)
 * @param scale    overall size, rolled a little either side of 1
 * @param tint     the skin colour, 0xRRGGBB
 */
public record BodyGenome(long seed, String plan, String torso, int segments, String head, String armL, String armR,
                         String legL, String legR, List<Growth> growths, String skin, String gait, List<String> quirks,
                         double scale, int tint) {

    public record Growth(String part, int segment, String socket) {}

    public boolean has(String quirk) {
        return quirks.contains(quirk);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seed", Long.toString(seed));
        m.put("plan", plan);
        m.put("torso", torso);
        m.put("segments", (double) segments);
        m.put("head", head);
        if (armL != null) m.put("arm_l", armL);
        if (armR != null) m.put("arm_r", armR);
        if (legL != null) m.put("leg_l", legL);
        if (legR != null) m.put("leg_r", legR);
        List<Object> gs = new ArrayList<>();
        for (Growth g : growths) gs.add(List.of(g.part(), (double) g.segment(), g.socket()));
        m.put("growths", gs);
        m.put("skin", skin);
        m.put("gait", gait);
        m.put("quirks", new ArrayList<Object>(quirks));
        m.put("scale", scale);
        m.put("tint", (double) tint);
        return Json.write(m);
    }

    public static BodyGenome fromJson(String text) {
        Map<String, Object> m = Json.parseObject(text);
        List<Growth> growths = new ArrayList<>();
        if (m.get("growths") instanceof List<?> gs) {
            for (Object o : gs) {
                if (o instanceof List<?> l && l.size() == 3 && l.get(0) instanceof String p && l.get(1) instanceof Number s && l.get(2) instanceof String k) {
                    growths.add(new Growth(p, s.intValue(), k));
                }
            }
        }
        List<String> quirks = new ArrayList<>();
        if (m.get("quirks") instanceof List<?> qs) for (Object q : qs) if (q instanceof String s) quirks.add(s);
        return new BodyGenome(Long.parseLong(str(m, "seed", "0")), str(m, "plan", ""), str(m, "torso", ""),
                (int) num(m, "segments", 1), str(m, "head", ""), str(m, "arm_l", null), str(m, "arm_r", null),
                str(m, "leg_l", null), str(m, "leg_r", null), List.copyOf(growths), str(m, "skin", ""), str(m, "gait", ""),
                List.copyOf(quirks), num(m, "scale", 1), (int) num(m, "tint", 0xFFFFFF));
    }

    private static String str(Map<String, Object> m, String k, String fallback) {
        return m.get(k) instanceof String s ? s : fallback;
    }

    private static double num(Map<String, Object> m, String k, double fallback) {
        return m.get(k) instanceof Number n ? n.doubleValue() : fallback;
    }
}
