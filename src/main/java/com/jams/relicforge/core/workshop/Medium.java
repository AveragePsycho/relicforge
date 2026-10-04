package com.jams.relicforge.core.workshop;

import java.util.Locale;

/**
 * What the work is quenched in. Water is balanced; oil is tougher (never brittle) but a little
 * less potent; essence is the most potent and infuses the work's leading element (an artifact
 * takes it as its element), but is the easiest to crack.
 *
 * @param ideal       the temperature (0..1) to quench at
 * @param brittleness how brittle the medium leaves the work at best
 * @param hardness    how hard it sets the work, against water's 1
 * @param potency     the potency it leaves in a relic, against water's 1
 */
public enum Medium {
    WATER(0.55, 0.05, 1.0, 1.0),
    OIL(0.62, 0.0, 0.9, 0.97),
    ESSENCE(0.5, 0.15, 1.05, 1.04);

    public final double ideal;
    public final double brittleness;
    public final double hardness;
    public final double potency;

    Medium(double ideal, double brittleness, double hardness, double potency) {
        this.ideal = ideal;
        this.brittleness = brittleness;
        this.hardness = hardness;
        this.potency = potency;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Medium byId(String id) {
        for (Medium m : values()) if (m.id().equals(id)) return m;
        return WATER;
    }

    public static Medium byIndex(int i) {
        return values()[Math.max(0, Math.min(values().length - 1, i))];
    }
}
