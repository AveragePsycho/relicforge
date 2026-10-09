package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A kind of place the world carves traps into (rf148), from {@code data/<ns>/relicforge/rune_trap_site/<id>.json}:
 * <pre>
 * { "structures": ["minecraft:stronghold", "#mypack:crypts"],   // structure ids or #structure tags
 *   "spawners": false,     // monster rooms: a spawner and the room around it
 *   "backrooms": false,    // every chunk of the Backrooms' levels
 *   "per_chunk": 0.6,      // traps carved, on average, in each new chunk of it
 *   "max_per_chunk": 2,
 *   "danger": 2,           // 0 ... 4: the relics set in them, how many runes, how much charge
 *   "traps": [] }          // the trap ids it may carve (empty: every trap made for its danger)
 * </pre>
 */
public record TrapSite(String id, List<String> structures, boolean spawners, boolean backrooms, double perChunk, int maxPerChunk,
                       int danger, List<String> traps) {
    public TrapSite {
        structures = List.copyOf(structures);
        traps = List.copyOf(traps);
        danger = Math.max(0, Math.min(4, danger));
    }

    /** How many traps a new chunk of it gets. */
    public int count(SeededRandom rng) {
        int n = (int) Math.floor(perChunk);
        if (rng.chance(perChunk - n)) n++;
        return Math.min(n, maxPerChunk);
    }

    /** A trap it may carve, by weight; null if none suits it. */
    public TrapBlueprint pick(List<TrapBlueprint> all, SeededRandom rng) {
        List<TrapBlueprint> ok = new ArrayList<>();
        for (TrapBlueprint b : all) {
            boolean named = traps.isEmpty() ? !b.hive() : traps.contains(b.id());
            if (b.weight() > 0 && b.at(danger) && named) ok.add(b);
        }
        return ok.isEmpty() ? null : rng.pickWeighted(ok, TrapBlueprint::weight);
    }

    public static TrapSite read(String id, Map<String, Object> m) {
        List<String> structures = new ArrayList<>();
        if (m.get("structures") instanceof List<?> l) for (Object o : l) structures.add(String.valueOf(o));
        List<String> traps = new ArrayList<>();
        if (m.get("traps") instanceof List<?> l) for (Object o : l) traps.add(String.valueOf(o));
        boolean spawners = Boolean.TRUE.equals(m.get("spawners")), backrooms = Boolean.TRUE.equals(m.get("backrooms"));
        if (structures.isEmpty() && !spawners && !backrooms) throw new IllegalArgumentException(id + ": names no structures, spawners or backrooms");
        double per = m.get("per_chunk") instanceof Number n ? n.doubleValue() : 0.5;
        int max = m.get("max_per_chunk") instanceof Number n ? n.intValue() : 2;
        int danger = m.get("danger") instanceof Number n ? n.intValue() : 1;
        return new TrapSite(id, structures, spawners, backrooms, Math.max(0, per), Math.max(0, max), danger, traps);
    }
}
