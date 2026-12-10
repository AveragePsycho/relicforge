package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies: how a piece is held, which picks the third and first person pose. Set by the parts, never by a gun class:
 * a Compact frame with no stock and nothing under the barrel to hold is one-handed (arm out, offhand free); a stocked
 * gun is shouldered with the left hand on the foregrip or handguard; a Heavy frame is carried low at the hip.
 */
public enum Hands {
    ONE, TWO, HIP;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Hands byId(String id) {
        for (Hands h : values()) if (h.id().equals(id)) return h;
        return TWO;
    }
}
