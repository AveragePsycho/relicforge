package com.jams.relicforge.core.puppet;

import com.jams.relicforge.core.summon.Remains;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a kill leaves on a puppeteer's workbench: the creature's remains (its shape and numbers, as a necromancer's
 * ossuary keeps them) and whether it was a boss (only a Mythic troupe ever keeps one). Unlike remains in an ossuary,
 * a frame is spent: building a puppet uses up its frame and every frame it takes a part from.
 */
public record Frame(Remains remains, boolean boss) {
    public Frame {
        if (remains == null) throw new IllegalArgumentException("a frame needs remains");
    }

    public double health() {
        return remains.health();
    }

    public double attack() {
        return remains.attack();
    }

    public String name() {
        return remains.name();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>(remains.toMap());
        if (boss) m.put("boss", 1.0);
        return m;
    }

    public static Frame fromMap(Map<?, ?> m) {
        return new Frame(Remains.fromMap(m), m.get("boss") instanceof Number n && n.doubleValue() != 0);
    }
}
