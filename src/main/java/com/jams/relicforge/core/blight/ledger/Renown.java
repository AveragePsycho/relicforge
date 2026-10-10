package com.jams.relicforge.core.blight.ledger;

/**
 * Standing with the Ledger: earned by contracts, it opens harder ones (by strain), more at once, and the Bargainer's
 * better stock.
 */
public final class Renown {
    private Renown() {}

    public static final int[] AT = {0, 40, 120, 300, 700, 1500, 3000};
    public static final String[] RANKS = {"unknown", "noted", "trusted", "sworn", "storied", "renowned", "legend"};

    public static int rank(int renown) {
        int r = 0;
        while (r + 1 < AT.length && renown >= AT[r + 1]) r++;
        return r;
    }

    /** Renown still needed for the next rank (0 at the top). */
    public static int toNext(int renown) {
        int r = rank(renown);
        return r + 1 < AT.length ? AT[r + 1] - renown : 0;
    }

    /** The highest strain of target a rank may take a contract on (the last rank: any). */
    public static int maxStrain(int rank) {
        return rank >= AT.length - 1 ? Integer.MAX_VALUE : 40 + 40 * rank;
    }

    /** How many contracts a rank may hold at once. */
    public static int slots(int rank) {
        return 2 + rank / 2;
    }

    /** The lowest rank that may take a contract on a target of this strain. */
    public static int needed(int strain) {
        for (int r = 0; r < AT.length; r++) if (strain <= maxStrain(r)) return r;
        return AT.length - 1;
    }
}
