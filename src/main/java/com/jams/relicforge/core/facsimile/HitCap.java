package com.jams.relicforge.core.facsimile;

/**
 * The one-shot guard (rf557, audit P11 G; Jams Q6 A): strong early Facsimiles and Mutants are intended, but a full-health
 * player dying to one leap or bite through diamond loses the fight in a single read. While a player is above
 * {@link #ABOVE} of their health, a single Facsimile or Mutant blow takes at most {@link #SHARE} of it. The tells stay as
 * they are, and a wounded player gets no such grace.
 */
public final class HitCap {
    private HitCap() {}

    /** The most of a player's max health one blow can take. */
    public static final double SHARE = 0.7;
    /** The guard holds while the player's health is above this share of their max. */
    public static final double ABOVE = 0.9;

    /** The damage a blow of {@code amount} does to a player at {@code health} of {@code max}. */
    public static float capped(float amount, float health, float max) {
        if (max <= 0 || health <= max * ABOVE) return amount;
        return (float) Math.min(amount, max * SHARE);
    }
}
