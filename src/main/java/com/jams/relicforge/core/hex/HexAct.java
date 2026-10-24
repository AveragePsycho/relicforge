package com.jams.relicforge.core.hex;

import java.util.Locale;

/**
 * What can be done to an effigy, and so to its creature (core.rite.HexcraftRite). Each costs charges; the numbers are at
 * a full link (1.0) and scale with the effigy's.
 * <ul>
 *   <li>{@link #PIN}: a pin through it: a share of a relic hit, and its legs slow for a moment.</li>
 *   <li>{@link #BURN}: held to a flame: it catches fire, and burns a little harder.</li>
 *   <li>{@link #SOAK} (Fabled): dunked: its fire goes out, it's slowed and weakened; a creature water hurts takes it hard.</li>
 *   <li>{@link #BIND} (Fabled): its legs tied: it can't move for a few seconds.</li>
 *   <li>{@link #CURSE} (Fabled): a whole curse (core.hex.HexCurse) for half a minute or more.</li>
 * </ul>
 */
public enum HexAct {
    PIN(1, false, 0.8, 3),
    BURN(1, false, 0.35, 4),
    SOAK(1, true, 0.3, 6),
    BIND(2, true, 0, 3),
    CURSE(3, true, 0, 30);

    /** Charges it spends. */
    public final int cost;
    private final boolean fabled;
    /** Its share of a relic hit, at a full link. */
    public final double share;
    /** Seconds whatever it lays lasts, at a full link. */
    public final double seconds;

    HexAct(int cost, boolean fabled, double share, double seconds) {
        this.cost = cost;
        this.fabled = fabled;
        this.share = share;
        this.seconds = seconds;
    }

    public boolean fabled() {
        return fabled;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static HexAct byId(String id) {
        for (HexAct a : values()) if (a.id().equals(id)) return a;
        return null;
    }

    /** Its hit at link {@code link}, as a share of a relic hit. */
    public double share(double link) {
        return share * link;
    }

    /** How long what it lays lasts at link {@code link}, in ticks (at least a second). */
    public int ticks(double link) {
        return (int) Math.max(20, Math.round(seconds * 20 * (0.5 + 0.5 * link)));
    }
}
