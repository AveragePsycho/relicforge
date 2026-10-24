package com.jams.relicforge.core.cultivate;

import java.util.Locale;

/**
 * The paths a cultivator walks (core.rite.CultivationRite), chosen on the panel: the body (hardened flesh, thrown
 * weight), the sword (keener blows, flying edges) or the spirit (a lighter step, techniques that reach further).
 */
public enum CultivatePath {
    BODY, SWORD, SPIRIT;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The path {@code id} names, or null. */
    public static CultivatePath byId(String id) {
        for (CultivatePath p : values()) if (p.id().equals(id)) return p;
        return null;
    }
}
