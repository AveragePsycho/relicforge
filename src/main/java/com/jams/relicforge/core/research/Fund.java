package com.jams.relicforge.core.research;

/**
 * Research (rf398, R3A, R4A): what the Ledger will pay a player for their research. Its capacity grows with level,
 * 20 + 4 per level; it refills a third of that each in-game day. A Finding costs its score; when the fund can't cover it
 * the biggest bag it can pay goes out now and the rest is owed, paid from later refills (whole, as soon as the fund can
 * hold it, or a full fund's worth when the debt is bigger).
 */
public final class Fund {
    private Fund() {}

    public static final long DAY = 24000;

    public static double capacity(int level) {
        return 20 + 4 * Math.max(1, level);
    }

    /** New Leaf, Deep Inkwell: the capacity times {@code scale} (it refills in step, a third of it a day). */
    public static double capacity(int level, double scale) {
        return capacity(level) * scale;
    }

    /** The fund after {@code ticks} of refilling. */
    public static double refilled(double stored, long ticks, int level) {
        return refilled(stored, ticks, level, 1);
    }

    public static double refilled(double stored, long ticks, int level, double scale) {
        double cap = capacity(level, scale);
        if (ticks <= 0) return Math.min(cap, stored);
        return Math.min(cap, stored + ticks * cap / 3.0 / DAY);
    }

    /** What a Finding of {@code score} is paid now, and what is owed. */
    public record Payment(double paid, double owed) {}

    public static Payment pay(double stored, double score, int level) {
        return pay(stored, score, level, 1);
    }

    public static Payment pay(double stored, double score, int level, double scale) {
        double paid = Math.max(0, Math.min(score, Math.min(stored, capacity(level, scale))));
        return new Payment(paid, Math.max(0, score - paid));
    }

    /** How much of a debt the fund pays now: the whole of it (or a full fund's worth) once it holds that much, else 0. */
    /** Whether a debt is too small to ever be worth a bag (it is dropped). */
    public static boolean forgiven(double owed) {
        return owed < Grade.NOTE.at;
    }

    public static double owedNow(double stored, double owed, int level) {
        return owedNow(stored, owed, level, 1);
    }

    public static double owedNow(double stored, double owed, int level, double scale) {
        if (owed < Grade.NOTE.at) return 0; // too little for a bag: see forgiven()
        double chunk = Math.min(owed, capacity(level, scale));
        return stored + 1e-9 >= chunk ? chunk : 0;
    }
}
