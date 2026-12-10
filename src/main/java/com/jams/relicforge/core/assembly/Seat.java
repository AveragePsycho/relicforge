package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies Q11 A: how well a part was seated by its gesture at the bench (thread, press, pin, and for forged pieces
 * peen, wind, buckle, set). A loose seat adds sway and strain; re-seat it any time.
 */
public enum Seat {
    SNUG(0, 1.0), FAIR(0.2, 1.1), LOOSE(0.5, 1.3);

    /** Strain the seat adds. */
    public final double strain;
    /** Sway multiplier. */
    public final double sway;

    Seat(double strain, double sway) {
        this.strain = strain;
        this.sway = sway;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Seat byId(String id) {
        for (Seat s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    /** The seat a gesture's score (0..1) gives: 0.75 and up snug, 0.4 and up fair, below that loose. */
    public static Seat of(double score) {
        return score >= 0.75 ? SNUG : score >= 0.4 ? FAIR : LOOSE;
    }
}
