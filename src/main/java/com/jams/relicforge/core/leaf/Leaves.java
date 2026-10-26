package com.jams.relicforge.core.leaf;

import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.stats.Assimilation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

/**
 * New Leaf (2026-10-26, Jams all A): at level 60 a player turns a fresh page of their Ledger. Their Assimilation goes
 * back to level 1 and every point with it; gear, relics, titles and research stay. Each page turned makes later
 * Assimilation XP come slower (+30% to earn the same, linear), at most five pages. They choose a {@link Path} for the
 * new run and take one {@link Echo} from a few offered: Paragon levels banked past 60 widen the offer.
 */
public final class Leaves {
    private Leaves() {}

    /** The most pages a player turns. */
    public static final int MAX = 5;
    /** How much more XP each page turned asks for the same level (+30%). */
    public static final double PENALTY = 0.30;
    /** The level a page can be turned at. */
    public static final int LEVEL = Assimilation.MAX_LEVEL;
    /** Echoes offered with nothing banked past 60, one more per {@link #PARAGON_PER_OFFER} Paragon, at most {@link #MAX_OFFERS}. */
    public static final int BASE_OFFERS = 3, PARAGON_PER_OFFER = 3, MAX_OFFERS = 6;
    /** What each kind of deed leans a run toward an Echo family (the tally that weights the next page's offers). */
    public static final int LEAN_CAST = 1, LEAN_KILL = 2, LEAN_CREW_KILL = 3, LEAN_DOSE = 5, LEAN_FINDING = 10, LEAN_TRAVEL = 10, LEAN_FORGE = 30;

    /** What earned XP is worth after {@code leaves} pages: 1 / (1 + 0.3 x pages). */
    public static double xpFactor(int leaves) {
        return 1.0 / (1.0 + PENALTY * Math.max(0, Math.min(MAX, leaves)));
    }

    /** Earned XP after the penalty; anything earned still counts for at least 1. */
    public static long afterPenalty(long xp, int leaves) {
        if (xp <= 0) return 0;
        return Math.max(1, Math.round(xp * xpFactor(leaves)));
    }

    /** The penalty as a percentage for the sheet ("+60%"). */
    public static int penaltyPercent(int leaves) {
        return (int) Math.round(PENALTY * 100 * Math.max(0, Math.min(MAX, leaves)));
    }

    /** Whether a player at {@code level} with {@code leaves} pages turned may turn another. */
    public static boolean canTurn(int level, int leaves) {
        return level >= LEVEL && leaves < MAX;
    }

    /** Paragon levels banked past 60 (the Blight's count: one per 40,000 XP). */
    public static int paragon(long xp) {
        return Math.max(0, HiveGrowth.level(xp) - Assimilation.MAX_LEVEL);
    }

    /** How many Echoes a page offers with {@code paragon} banked. */
    public static int offerCount(int paragon) {
        return Math.min(MAX_OFFERS, BASE_OFFERS + Math.max(0, paragon) / PARAGON_PER_OFFER);
    }

    /**
     * The Echoes a page offers: {@code count} of those not yet held, drawn by weight, a family the run leaned toward
     * ({@code tally}, by {@link Echo.Family} ordinal) up to four times as likely. The same seed, pages and tally give the
     * same offer, so what the book shows is what the server takes.
     */
    public static List<Echo> offers(long seed, int leaves, Collection<Echo> held, int[] tally, int count) {
        List<Echo> pool = new ArrayList<>();
        for (Echo e : Echo.values()) if (!held.contains(e)) pool.add(e);
        int top = 0;
        if (tally != null) for (int t : tally) top = Math.max(top, t);
        Random rng = new Random(Seeds.combine(seed, 0x1EAF0000L + leaves));
        List<Echo> out = new ArrayList<>();
        while (out.size() < count && !pool.isEmpty()) {
            double[] w = new double[pool.size()];
            double sum = 0;
            for (int i = 0; i < w.length; i++) {
                int f = pool.get(i).family.ordinal();
                int t = tally != null && f < tally.length ? Math.max(0, tally[f]) : 0;
                w[i] = 1 + (top > 0 ? 3.0 * t / top : 0);
                sum += w[i];
            }
            double r = rng.nextDouble() * sum;
            int pick = w.length - 1;
            for (int i = 0; i < w.length; i++) {
                r -= w[i];
                if (r < 0) {
                    pick = i;
                    break;
                }
            }
            out.add(pool.remove(pick));
        }
        return out;
    }

    /** A page's number as the book prints it: I to V (and on, should a pack raise the cap). */
    public static String roman(int n) {
        if (n <= 0) return "";
        int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] s = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) while (n >= v[i]) {
            b.append(s[i]);
            n -= v[i];
        }
        return b.toString();
    }
}
