package com.jams.relicforge.core.sonance;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One frequency a Sonance relic knows, or is still learning (the Sonance cornerstone): a kind of creature or
 * block, the note it rings at ({@link Notes#of}, the same for every relic and every world) and how many times
 * the relic has heard it.
 *
 * @param kind  {@link #CREATURE} or {@link #BLOCK}
 * @param id    its registry id ("minecraft:zombie", "minecraft:glass")
 * @param name  its translation key, for the panel
 * @param note  0-23, two octaves from F#3 as a note block plays them
 * @param heard how many times it has been heard (hits, pings)
 */
public record Tuning(String kind, String id, String name, int note, int heard) {
    public static final String CREATURE = "creature", BLOCK = "block";

    public Tuning {
        kind = BLOCK.equals(kind) ? BLOCK : CREATURE;
        id = id == null ? "" : id;
        name = name == null ? "" : name;
        note = Math.floorMod(note, Notes.COUNT);
        heard = Math.max(0, heard);
    }

    /** A first hearing of {@code id}, at its own note. */
    public static Tuning of(String kind, String id, String name) {
        return new Tuning(kind, id, name, Notes.of(id), 1);
    }

    public boolean block() {
        return kind.equals(BLOCK);
    }

    public boolean same(String kind, String id) {
        return this.kind.equals(kind) && this.id.equals(id);
    }

    public Tuning heardAgain() {
        return new Tuning(kind, id, name, note, heard + 1);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("id", id);
        m.put("name", name);
        m.put("note", (double) note);
        m.put("heard", (double) heard);
        return m;
    }

    public static Tuning fromMap(Map<?, ?> m) {
        return new Tuning(String.valueOf(m.get("kind")), String.valueOf(m.get("id")), m.get("name") == null ? "" : String.valueOf(m.get("name")),
                m.get("note") instanceof Number n ? n.intValue() : Notes.of(String.valueOf(m.get("id"))),
                m.get("heard") instanceof Number h ? h.intValue() : 1);
    }
}
