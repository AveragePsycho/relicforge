package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies (2026-12-10): how heavy a component is built. A slot seats only a component of its frame's mount; a part
 * that doesn't fit simply doesn't slide on (nothing says why). Sights are the one exception: every frame has the same rail.
 */
public enum Mount {
    LIGHT, STANDARD, HEAVY;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Mount byId(String id) {
        for (Mount m : values()) if (m.id().equals(id)) return m;
        return null;
    }
}
