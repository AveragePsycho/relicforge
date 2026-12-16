package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.city.CitySite;

/**
 * The city building a body was taken in, kept in bits 48-55 of its seed (just under {@link BloomKind}'s top byte) so its
 * clothes can follow the place (scrubs from a hospital, fatigues from a base). 0 is unknown: open street, a seed made
 * before hints were stamped, or a spawn egg. Otherwise the {@link CitySite} ordinal ({@code NONE} is 0, so the two agree).
 * Bits 0-47 stay the body's own random bits.
 */
public final class BloomSiteHint {
    private BloomSiteHint() {}

    public static final int SHIFT = 48;
    private static final long MASK = 0xFFL << SHIFT;

    /** {@code seed} with {@code site} in bits 48-55 (the rest kept). */
    public static long stamp(long seed, CitySite site) {
        return (seed & ~MASK) | ((long) site.ordinal() << SHIFT);
    }

    /** The site a seed was stamped with, {@link CitySite#NONE} when unknown. */
    public static CitySite of(long seed) {
        int v = (int) ((seed >>> SHIFT) & 0xFF);
        CitySite[] all = CitySite.values();
        return v < all.length ? all[v] : CitySite.NONE;
    }
}
