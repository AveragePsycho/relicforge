package com.jams.relicforge.core.rune.works;

/**
 * The Mana Governor's numbers (Create integration, layer 2; C3 A one way, C5 A pay for the load drawn). A Governor turns
 * its shaft at its frame's speed and offers a stress capacity by its size; it pays Mana only for the share of the
 * network's load it carries, about 1 Mana a second for each 256 stress. When its keystone can't pay for the load at full
 * speed it turns at a half or a quarter, and Create's load falls with the speed; with nothing at all it stops. All of these
 * numbers are placeholders for playtesting.
 */
public final class GovernorRules {
    private GovernorRules() {}

    /** Speed it turns at, rpm, by frame tier (Crude, Tempered, Resonant). */
    public static final int[] RPM = {16, 32, 64};
    /** Stress capacity each frame block adds at that speed, by tier. */
    public static final int[] STRESS_PER_BLOCK = {32, 64, 128};
    /** Stress carried for a second per Mana. */
    public static final double STRESS_PER_MANA = 256;
    /** The shares of full speed it steps down through as Mana runs short. */
    public static final double[] STEPS = {1, 0.5, 0.25};

    private static int t(int tier) {
        return Math.max(0, Math.min(2, tier));
    }

    public static int rpm(int tier) {
        return RPM[t(tier)];
    }

    /** Stress capacity at full speed of a Governor of {@code blocks} frame blocks. */
    public static double capacity(int tier, int blocks) {
        return STRESS_PER_BLOCK[t(tier)] * (double) Math.max(1, blocks);
    }

    /** What Create's generator asks for: capacity per rpm (Create multiplies it by the speed). */
    public static float perRpm(int tier, int blocks) {
        return (float) (capacity(tier, blocks) / rpm(tier));
    }

    /** Mana to carry {@code stress} for {@code seconds} (before the keystone's bends). */
    public static double mana(double stress, double seconds) {
        return Math.max(0, stress) / STRESS_PER_MANA * seconds;
    }

    /**
     * The share of full speed to turn at next: the fastest step whose bill {@code fullBill * step} the keystone's
     * {@code charge} covers. A Governor with no load turns at full speed for nothing; one that can't pay even a quarter stops.
     */
    public static double share(double charge, double fullBill) {
        if (fullBill <= 0) return 1;
        for (double s : STEPS) if (fullBill * s <= charge + 1e-9) return s;
        return 0;
    }

    /**
     * The load at full speed, read from the load drawn at {@code share} of it (Create's load scales with speed); a stopped
     * Governor keeps the last it knew.
     */
    public static double fullLoad(double drawn, double share, double known) {
        return share > 0 ? Math.max(0, drawn) / share : known;
    }

    /** The share of a network's load a generator carries: its part of the network's capacity, never more than all of it. */
    public static double carried(double networkStress, double networkCapacity, double ownCapacity) {
        if (networkStress <= 0 || ownCapacity <= 0) return 0;
        if (networkCapacity <= 0) return networkStress;
        return networkStress * Math.min(1, ownCapacity / networkCapacity);
    }
}
