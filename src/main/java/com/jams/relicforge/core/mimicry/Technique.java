package com.jams.relicforge.core.mimicry;

import com.jams.relicforge.core.ui.panel.Txt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One copied move in a Mimicry relic's library (rf443): what it was copied from and what casting it fires. A copy is
 * a small relic of its own, cast at the mimic relic's rarity and level ({@code delivery}, {@code form},
 * {@code payloads}, {@code elements}), so every move the mod can already cast can be a copy.
 *
 * @param id       stable identity: the same move seen again is the same copy ("mob:minecraft:blaze/shot",
 *                 "head:pool/undertow", "relic:1234", "fused:a+b")
 * @param who      who it was copied from: a translation key (an entity's description id) or, with {@code whoLit},
 *                 a name as written (a relic's)
 * @param move     the move's id: its name is {@code mimicry.relicforge.move.<move>}
 * @param source   {@link #MOB}, {@link #BOSS} (a trophy), {@link #PLAYER} or {@link #FUSED}
 * @param mastery  0 to {@link MimicryRules#MASTERY_MAX}: grows as it is cast and seen again
 * @param parents  a fused copy's two parents (Mythic), empty otherwise
 */
public record Technique(String id, String who, boolean whoLit, String move, String source, String delivery, String form,
                        List<String> payloads, List<String> elements, int mastery, List<Technique> parents) {

    public static final String MOB = "mob", BOSS = "boss", PLAYER = "player", FUSED = "fused";

    public Technique {
        id = id == null ? "" : id;
        who = who == null ? "" : who;
        move = move == null ? "" : move;
        source = source == null || source.isEmpty() ? MOB : source;
        delivery = delivery == null ? "" : delivery;
        form = form == null ? "" : form;
        payloads = List.copyOf(payloads);
        elements = List.copyOf(elements);
        mastery = Math.max(0, Math.min(MimicryRules.MASTERY_MAX, mastery));
        parents = List.copyOf(parents);
    }

    /** A boss's move: kept apart from the library's count and never forgotten to make room. */
    public boolean trophy() {
        return BOSS.equals(source);
    }

    public boolean fused() {
        return FUSED.equals(source);
    }

    public Technique withMastery(int m) {
        return new Technique(id, who, whoLit, move, source, delivery, form, payloads, elements, m, parents);
    }

    /** Its name for a panel or a message: "Blaze's Fireballs", or a fused copy's two parents. */
    public Map<String, Object> label() {
        if (fused() && parents.size() == 2) {
            return Txt.of("mimicry.relicforge.fused", parents.get(0).label(), parents.get(1).label());
        }
        Map<String, Object> whoText = whoLit ? Txt.lit(who) : Txt.of(who);
        return Txt.of("mimicry.relicforge.copy", whoText, Txt.of("mimicry.relicforge.move." + move));
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("who", who);
        if (whoLit) m.put("lit", true);
        m.put("move", move);
        m.put("source", source);
        m.put("delivery", delivery);
        if (!form.isEmpty()) m.put("form", form);
        m.put("payloads", payloads);
        m.put("elements", elements);
        m.put("mastery", (double) mastery);
        if (!parents.isEmpty()) {
            List<Object> ps = new ArrayList<>();
            for (Technique p : parents) ps.add(p.toMap());
            m.put("parents", ps);
        }
        return m;
    }

    public static Technique fromMap(Map<?, ?> m) {
        List<Technique> parents = new ArrayList<>();
        if (m.get("parents") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> pm) parents.add(fromMap(pm));
        return new Technique(str(m, "id"), str(m, "who"), Boolean.TRUE.equals(m.get("lit")), str(m, "move"), str(m, "source"),
                str(m, "delivery"), str(m, "form"), strings(m.get("payloads")), strings(m.get("elements")),
                m.get("mastery") instanceof Number n ? n.intValue() : 0, parents);
    }

    private static String str(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v == null ? "" : String.valueOf(v);
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }
}
