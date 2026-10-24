package com.jams.relicforge.core.barrier;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Barrier Arts relic has learned (cornerstone 40), kept on its stack: its practice (one point a cast, two for a
 * box that fits closely), the chain of techniques its casts go through in turn, where in the chain it is, and how many
 * boxes it has crushed. Pure and immutable.
 */
public record BarrierArts(int practice, List<String> chain, int step, int crushed) {

    public static final BarrierArts FRESH = new BarrierArts(0, List.of(Technique.BOX.id(), Technique.SLAB.id()), 0, 0);
    /** A box at least this snug (target volume over box volume) counts double practice. */
    public static final double CLOSE_FIT = 0.6;

    public BarrierArts {
        practice = Math.max(0, practice);
        List<String> c = new ArrayList<>();
        if (chain != null) for (String id : chain) if (Technique.byId(id) != null) c.add(id);
        if (c.isEmpty()) c.add(Technique.BOX.id());
        chain = List.copyOf(c);
        step = Math.floorMod(step, chain.size());
        crushed = Math.max(0, crushed);
    }

    /** Fitted to what a relic of {@code rarity} with {@code slots} chain slots can hold: only techniques it knows. */
    public BarrierArts fitted(Rarity rarity, int slots) {
        List<String> c = new ArrayList<>();
        for (String id : chain) {
            Technique t = Technique.byId(id);
            if (t != null && t.known(rarity, practice) && c.size() < Math.max(1, slots)) c.add(id);
        }
        return new BarrierArts(practice, c, step, crushed);
    }

    /** The technique the next cast raises. */
    public Technique next() {
        return Technique.byId(chain.get(step));
    }

    /** After raising the chain's current technique (fit is the box's, or 0): practice, and the chain steps on. */
    public BarrierArts raised(double fit, double practiceMult) {
        int gained = (int) Math.round((fit >= CLOSE_FIT ? 2 : 1) * Math.max(0.5, practiceMult));
        return new BarrierArts(practice + Math.max(1, gained), chain, step + 1, crushed);
    }

    /** The chain went idle: it starts over. */
    public BarrierArts reset() {
        return step == 0 ? this : new BarrierArts(practice, chain, 0, crushed);
    }

    public BarrierArts crushedOne() {
        return new BarrierArts(practice, chain, step, crushed + 1);
    }

    /** Slot {@code i} of the chain holds {@code t} (null: emptied; past the end: added), within {@code slots}. */
    public BarrierArts withSlot(int i, Technique t, int slots) {
        List<String> c = new ArrayList<>(chain);
        if (t == null) {
            if (i < c.size() && c.size() > 1) c.remove(i);
        } else if (i < c.size()) {
            c.set(i, t.id());
        } else if (c.size() < slots) {
            c.add(t.id());
        }
        return new BarrierArts(practice, c, 0, crushed);
    }

    /** The techniques a relic of {@code rarity} knows, in order. */
    public List<Technique> known(Rarity rarity) {
        List<Technique> out = new ArrayList<>();
        for (Technique t : Technique.values()) if (t.known(rarity, practice)) out.add(t);
        return out;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("practice", (double) practice);
        m.put("chain", new ArrayList<Object>(chain));
        m.put("step", (double) step);
        m.put("crushed", (double) crushed);
        return Json.write(m);
    }

    public static BarrierArts fromJson(String text) {
        if (text == null || text.isBlank()) return FRESH;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<String> c = new ArrayList<>();
            if (m.get("chain") instanceof List<?> l) for (Object o : l) c.add(String.valueOf(o));
            return new BarrierArts((int) num(m, "practice"), c, (int) num(m, "step"), (int) num(m, "crushed"));
        } catch (RuntimeException e) {
            return FRESH;
        }
    }

    private static double num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.doubleValue() : 0;
    }
}
