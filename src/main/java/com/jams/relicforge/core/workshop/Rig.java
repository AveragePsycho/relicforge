package com.jams.relicforge.core.workshop;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Expandable stations: what a station is built as when a game opens ({@link StationBody}): its body's size, its grade
 * and the parts that count. The server sends it with the game and keeps it, so the replay plays the same station the
 * smith saw. {@link #NONE} is a bare core (a lone block, a practice run, a station still on the old ladder).
 */
public record Rig(String station, int size, int grade, Map<String, Integer> parts) {
    public static final Rig NONE = new Rig("", 1, 1, Map.of());

    public Rig {
        station = station == null ? "" : station;
        size = Math.max(1, size);
        parts = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(parts));
    }

    public int count(String part) {
        return parts.getOrDefault(part, 0);
    }

    public boolean has(String part) {
        return count(part) > 0;
    }

    /** Parts counted toward the level: every built part, not the notes a game carries (see {@link #NOTES}). */
    public int partCount() {
        int n = 0;
        for (Map.Entry<String, Integer> e : parts.entrySet()) if (!NOTES.contains(e.getKey())) n += e.getValue();
        return n;
    }

    /** Things a game's rig carries that aren't built parts: a striker beside the anvil, a trough's warmth. */
    /**
     * Co-op (Jams 2026-11-07): a second smith crouched at the station when its game opens. At the trough, mill, lathe and
     * stitching frame they stand in for one missing part (hoist, treadle, treadle, loom); where that part is built they add nothing.
     */
    public static final String PARTNER = "partner";

    public static final java.util.Set<String> NOTES = java.util.Set.of("striker", "bath", "suited", "partner");

    /** This rig with {@code part} set to {@code n} (0 removes it). */
    public Rig with(String part, int n) {
        Map<String, Integer> p = new LinkedHashMap<>(parts);
        if (n <= 0) p.remove(part);
        else p.put(part, n);
        return new Rig(station, size, grade, p);
    }

    public int level() {
        return StationBody.level(grade, partCount());
    }

    /** {@code station|size|grade|part=n,part=n}. */
    public String encode() {
        StringBuilder b = new StringBuilder().append(station).append('|').append(size).append('|').append(grade).append('|');
        boolean first = true;
        for (Map.Entry<String, Integer> e : parts.entrySet()) {
            if (!first) b.append(',');
            first = false;
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    public static Rig decode(String s) {
        if (s == null || s.isEmpty()) return NONE;
        String[] f = s.split("\\|", -1);
        if (f.length < 4) return NONE;
        try {
            Map<String, Integer> parts = new LinkedHashMap<>();
            for (String kv : f[3].split(",")) {
                int eq = kv.indexOf('=');
                if (eq > 0) parts.put(kv.substring(0, eq), Math.max(0, Math.min(9, Integer.parseInt(kv.substring(eq + 1)))));
            }
            return new Rig(f[0], Math.min(25, Integer.parseInt(f[1])), Integer.parseInt(f[2]), parts);
        } catch (RuntimeException e) {
            return NONE;
        }
    }
}
