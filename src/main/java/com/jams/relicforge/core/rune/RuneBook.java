package com.jams.relicforge.core.rune;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every rune that can be carved (rf85), found by its shape. Built from the shipped and datapack rune
 * JSON (a pack can replace a rune by id or remove it with {@code "disabled": true}).
 */
public final class RuneBook {
    private final Map<String, RuneDef> byId = new LinkedHashMap<>();
    private final Map<String, RuneDef> byShape = new LinkedHashMap<>();

    /** Adds a rune, replacing any with the same id. Throws if another rune already has its shape. */
    public void add(RuneDef def) {
        RuneDef old = byId.remove(def.id());
        if (old != null) byShape.remove(old.shape());
        RuneDef clash = byShape.get(def.shape());
        if (clash != null) {
            if (old != null) add(old);
            throw new IllegalArgumentException(def.id() + " has the same shape as " + clash.id() + " (" + def.shape() + ")");
        }
        byId.put(def.id(), def);
        byShape.put(def.shape(), def);
    }

    public void remove(String id) {
        RuneDef old = byId.remove(id);
        if (old != null) byShape.remove(old.shape());
    }

    /** The rune a stroke reads as, or null. */
    public RuneDef read(Stroke s) {
        String shape = s.canonical();
        return shape.isEmpty() ? null : byShape.get(shape);
    }

    public RuneDef get(String id) {
        return byId.get(id);
    }

    public Collection<RuneDef> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    /**
     * A book from rune JSON by id (as loaded from data packs, later packs last). Entries with
     * {@code "disabled": true} remove the rune. Bad entries are skipped and reported to {@code problems}.
     */
    public static RuneBook of(Map<String, Map<String, Object>> entries, java.util.function.Consumer<String> problems) {
        RuneBook b = new RuneBook();
        for (Map.Entry<String, Map<String, Object>> e : entries.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue().get("disabled"))) {
                b.remove(e.getKey());
                continue;
            }
            try {
                b.add(RuneDef.read(e.getKey(), e.getValue()));
            } catch (IllegalArgumentException ex) {
                problems.accept(ex.getMessage());
            }
        }
        return b;
    }
}
