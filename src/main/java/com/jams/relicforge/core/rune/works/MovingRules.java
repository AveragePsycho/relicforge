package com.jams.relicforge.core.rune.works;

/**
 * Machines that work while they ride a Create contraption (Create integration, layer 3 step C). Every other carving sleeps
 * while it moves; a Bore, a Reaper and a Gather keep working, paid from the Mana in Cisterns carried on the same
 * contraption. With no Cistern, or only empty ones, they sleep too. The numbers are placeholders for playtesting.
 */
public final class MovingRules {
    private MovingRules() {}

    /** Layers a moving Bore digs: its hole and the two under it, along its own down (so on a bearing it digs sideways). */
    public static final int BORE_REACH = 3;
    /** Mana a moving Gather spends for each item it takes into the contraption's storage. */
    public static final double GATHER_MANA = 0.1;
    /** Items a moving Gather takes in one cycle (an Intake port's share). */
    public static final int GATHER_ITEMS = 16;

    /** Whether a module of this kind works while it moves (the Gather is a port, not a module). */
    public static boolean works(ModuleKind kind) {
        return kind == ModuleKind.BORE || kind == ModuleKind.REAPER;
    }

    /** The Mana the carried Cisterns hold together. */
    public static double held(double[] cisterns) {
        double sum = 0;
        for (double c : cisterns) sum += Math.max(0, c);
        return sum;
    }

    /**
     * Pays {@code cost} out of the carried Cisterns, first one first, and says whether it could. Nothing is taken when they
     * can't cover the whole of it.
     */
    public static boolean pay(double[] cisterns, double cost) {
        if (cost <= 0) return true;
        if (held(cisterns) + 1e-9 < cost) return false;
        double left = cost;
        for (int i = 0; i < cisterns.length && left > 0; i++) {
            double take = Math.min(Math.max(0, cisterns[i]), left);
            cisterns[i] -= take;
            left -= take;
        }
        return true;
    }
}
