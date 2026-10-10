package com.jams.relicforge.core.blight;

/**
 * What a blighted creature's strain buys (design: project files blight/blight-design.md, section 5). Strain has no
 * ceiling; every number here keeps growing with it, with the steep parts damped so a strain of 200 is brutal but not
 * a one-shot machine.
 */
public final class Strain {
    private Strain() {}

    /** The infection is still taking (convulsing, lattice just cracking). */
    public static final int INFECTED = 1;
    /** Blighted: chitin, comb, the hive's light in its seams. */
    public static final int BLIGHTED = 2;
    /** Deep blight: mostly chitin; parts start to come away from the body. */
    public static final int DEEP = 3;
    /**
     * Hollowed: beyond recognition. Its parts float apart round a lit core, its bulk is hollowed to a chitin cage, its
     * head repeats in a ring, and it walks on chitin stilts.
     */
    public static final int HOLLOWED = 4;
    /**
     * Salvaged (rf217; the Works design section 6): a skin stage past Hollowed, never a living creature's, for body parts
     * the Blight uses: a moving part (an Amalgam's borrowed body, a rotor's figures), a structural one (mostly plate),
     * and a specimen in the Index (cleanest). Only the skin uses these; see {@link Rot#salvage}.
     */
    public static final int SALVAGED = 5, SALVAGED_PLATE = 6, SALVAGED_SPECIMEN = 7;
    /** Strain from which a blighted creature looks {@link #DEEP}, and {@link #HOLLOWED}. */
    public static final int DEEP_FROM = 30, HOLLOWED_FROM = 60;

    /** The look for a creature that has finished turning. */
    public static int stage(int strain) {
        return strain >= HOLLOWED_FROM ? HOLLOWED : strain >= DEEP_FROM ? DEEP : BLIGHTED;
    }

    /** Max health multiplier: x(1 + S/20) up to strain 100, then a gentler x0.03 per strain. */
    public static double health(int strain) {
        int s = Math.max(0, strain);
        return s <= 100 ? 1 + s / 20.0 : 6 + (s - 100) * 0.03;
    }

    /** Attack damage multiplier: x(1 + S/40), then x0.012 per strain past 100. */
    public static double damage(int strain) {
        int s = Math.max(0, strain);
        return s <= 100 ? 1 + s / 40.0 : 3.5 + (s - 100) * 0.012;
    }

    /** Armour added: chitin, 2 at strain 0 rising to 12, never more than 20. */
    public static double armour(int strain) {
        return Math.min(20, 2 + Math.max(0, strain) / 10.0);
    }

    /** How many mutations: 1, plus one every 15 strain. */
    public static int mutations(int strain) {
        return 1 + Math.max(0, strain) / 15;
    }
}
