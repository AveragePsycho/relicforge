package com.jams.relicforge.core.season;

/**
 * How far one player got, as season filters read it: Assimilation level, power (core.pvp.Standing's effective level),
 * New Leaf pages, peak level, the best rank they hold ({@link Ranks}), hours played and days since last seen. Pure.
 */
public record Profile(int level, double power, int pages, int peak, int bestTier, double hoursPlayed, double daysAway) {
}
