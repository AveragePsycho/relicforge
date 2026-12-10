package com.jams.relicforge.core.assembly;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Assemblies: what a built piece does, compiled once at the bench and cached on the stack (design doc, Performance),
 * so firing reads one tag. It speaks the effect language relics use: a delivery id, elements and on-hit effects, so
 * targeting, ally safety, PvP rules and juice come from the relic code.
 *
 * <p>Numbers (by key): damage, range, spread, speed, rate, recoil, sway, handling, zoom, heat, cool, shots, burst,
 * pellets, capacity, reload, rack, spin, pierce, chain, push, stab, mend, misfire, crack, slow; sprayers cone, aim_cone,
 * reach, potency, tank, flow; drives charge, blow, combo, arc; tools area, reach, level, fortune. Flags: ready, coil,
 * muffle, mark, homing, flat, latch, hook, fuse, braced, kick, no_sprint, lob, grind, autosmelt, chilled, redstone,
 * vein, magnet, ore_sense, mending, jam_free.
 */
public final class Profile {
    public final Family family;
    public String delivery = "";
    public FireMode mode = FireMode.SEMI;
    public Hands hands = Hands.TWO;
    /** What the bench reads the build as (Q23 A: a label only), a lang key tail like "marksman_rifle". */
    public String reads = "";
    public final Map<String, Double> n = new LinkedHashMap<>();
    public final Set<String> flags = new LinkedHashSet<>();
    public final List<String> elements = new ArrayList<>();
    /** On-hit effects at the exit: ignite, frost, arc. */
    public final List<String> onHit = new ArrayList<>();
    /** What the shot trails (an element id), or "". */
    public String trail = "";
    /** Who the payload lands on (target runes); empty = anyone the relic rules allow. */
    public final Set<String> targets = new LinkedHashSet<>();
    /** What a not-ready piece is missing (slot ids). */
    public final List<String> missing = new ArrayList<>();
    /** A tool's seated enchantment ("" for none). */
    public String enchant = "";

    public Profile(Family family) {
        this.family = family;
    }

    public double get(String k) {
        return n.getOrDefault(k, 0.0);
    }

    public double get(String k, double fallback) {
        return n.getOrDefault(k, fallback);
    }

    public int getInt(String k) {
        return (int) Math.round(get(k));
    }

    public Profile set(String k, double v) {
        n.put(k, Math.round(v * 10000) / 10000.0);
        return this;
    }

    public Profile mul(String k, double by) {
        if (n.containsKey(k)) set(k, get(k) * by);
        return this;
    }

    public Profile add(String k, double by) {
        return set(k, get(k) + by);
    }

    public boolean is(String flag) {
        return flags.contains(flag);
    }

    public boolean ready() {
        return is("ready");
    }

    /** family|delivery|mode|hands|reads|trail|enchant|elements(,)|onHit(,)|targets(,)|missing(,)|flags(,)|k=v,k=v */
    public String encode() {
        StringBuilder num = new StringBuilder();
        for (Map.Entry<String, Double> e : n.entrySet()) {
            if (num.length() > 0) num.append(',');
            num.append(e.getKey()).append('=').append(e.getValue());
        }
        return String.join("|", family.id(), delivery, mode.id(), hands.id(), reads, trail, enchant,
                String.join(",", elements), String.join(",", onHit), String.join(",", targets), String.join(",", missing),
                String.join(",", flags), num.toString());
    }

    public static Profile decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 13) return null;
        Family f = Family.byId(p[0]);
        if (f == null) return null;
        Profile r = new Profile(f);
        r.delivery = p[1];
        for (FireMode m : FireMode.values()) if (m.id().equals(p[2])) r.mode = m;
        r.hands = Hands.byId(p[3]);
        r.reads = p[4];
        r.trail = p[5];
        r.enchant = p[6];
        split(p[7], r.elements);
        split(p[8], r.onHit);
        split(p[9], r.targets);
        split(p[10], r.missing);
        split(p[11], r.flags);
        if (!p[12].isEmpty()) for (String kv : p[12].split(",")) {
            int eq = kv.indexOf('=');
            if (eq < 0) continue;
            try {
                r.n.put(kv.substring(0, eq), Double.parseDouble(kv.substring(eq + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return r;
    }

    private static void split(String s, java.util.Collection<String> into) {
        if (s.isEmpty()) return;
        for (String x : s.split(",")) if (!x.isEmpty()) into.add(x);
    }
}
