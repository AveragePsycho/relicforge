package com.jams.relicforge.core.hex;

import java.util.Locale;

/**
 * A Fabled Hexcraft relic's whole curses, laid through an effigy (HexAct.CURSE) and chosen on the panel.
 * <ul>
 *   <li>{@link #FRAILTY}: blows land on it a third harder.</li>
 *   <li>{@link #WASTING}: it withers, and nothing heals it.</li>
 *   <li>{@link #DREAD}: it's weak and slow, and its blows land softer.</li>
 * </ul>
 */
public enum HexCurse {
    FRAILTY, WASTING, DREAD;

    /** Frailty: what blows on it are multiplied by. Dread: what its blows are multiplied by. */
    public static final double FRAIL = 1.33, DREADFUL = 0.7;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static HexCurse byId(String id) {
        for (HexCurse c : values()) if (c.id().equals(id)) return c;
        return FRAILTY;
    }
}
