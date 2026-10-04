package com.jams.relicforge.core.workshop;

import java.util.Locale;

/**
 * What the work is quenched in. Water is balanced; oil draws heat gently, so the gap between skin
 * and core opens slowly, and it shrugs off light strain (it leaves the work a little softer and
 * less potent); essence cools fastest and is the most potent, infusing the work's leading element (an
 * artifact takes it as its element), but it cracks under the least strain.
 *
 * @param rate        how fast it draws heat from the skin, against water's 1
 * @param tolerance   how wide the skin-to-core gap can open before the work strains
 * @param brittleness how brittle the medium leaves the work at best
 * @param hardness    how hard it sets the work, against water's 1
 * @param potency     the potency it leaves in a relic, against water's 1
 */
public enum Medium {
    WATER(1.0, 0.16, 0.05, 1.0, 1.0),
    OIL(0.55, 0.13, 0.0, 0.9, 0.97),
    ESSENCE(1.15, 0.13, 0.12, 1.05, 1.04);

    public final double rate;
    public final double tolerance;
    public final double brittleness;
    public final double hardness;
    public final double potency;

    Medium(double rate, double tolerance, double brittleness, double hardness, double potency) {
        this.rate = rate;
        this.tolerance = tolerance;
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
