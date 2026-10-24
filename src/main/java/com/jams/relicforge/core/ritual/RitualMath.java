package com.jams.relicforge.core.ritual;

import java.util.Map;

/**
 * How strong a performed ritual comes out (core.rite.RitualistRite): 1 to start, plus what its offerings are worth (at
 * most {@link #OFFERING_CAP}), a little for each candle past what it needs, a quarter for each performer beside the first
 * and a fifth for each anointed kill in its circle. Pure.
 */
public final class RitualMath {
    private RitualMath() {}

    public static final double OFFERING_CAP = 2, CANDLE = 0.08, CANDLE_CAP = 0.4, PERFORMER = 0.25, BLOOD = 0.2, BLOOD_CAP = 1;
    public static final int MAX_PERFORMERS = 5, MAX_OFFERINGS = 8;

    /** What {@code items} (item id to count, at most {@link #MAX_OFFERINGS} counted in all) are worth to {@code r}. */
    public static double offerings(Ritual r, Map<String, Integer> items) {
        double v = 0;
        int counted = 0;
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            Double each = r.offerings().get(e.getKey());
            if (each == null) continue;
            int n = Math.min(e.getValue(), MAX_OFFERINGS - counted);
            v += each * n;
            counted += n;
            if (counted >= MAX_OFFERINGS) break;
        }
        return Math.min(OFFERING_CAP, v);
    }

    public static double strength(Ritual r, double offerings, int candles, int performers, int blood) {
        double s = 1 + Math.min(OFFERING_CAP, offerings);
        s += Math.min(CANDLE_CAP, CANDLE * Math.max(0, candles - r.candles()));
        s += PERFORMER * Math.max(0, Math.min(MAX_PERFORMERS, performers) - 1);
        s += Math.min(BLOOD_CAP, BLOOD * Math.max(0, blood));
        return s;
    }
}
