package com.jams.relicforge.core.research;

import java.util.List;

/**
 * Research (rf398): how notable a deed was for the one who did it.
 * <pre>
 * score = base x threat x qualifiers x novelty x inquiry x legitimacy / party
 * </pre>
 * Qualifiers stack with diminishing returns: the heaviest counts in full, each further one only for the square root of
 * its weight, so three silly handicaps don't compound into Mythic loot. Threat halves or doubles every ten levels of gap.
 */
public final class Notability {
    private Notability() {}

    /** How much a deed on a line of inquiry is worth more. */
    public static final double INQUIRY = 1.5;

    /** The factor for something {@code targetLevel} against a doer of {@code playerLevel}: 0.25 to 4 (1 if unknown). */
    public static double threat(int targetLevel, int playerLevel) {
        if (targetLevel < 0) return 1;
        double f = Math.pow(2, (targetLevel - playerLevel) / 10.0);
        return Math.max(0.25, Math.min(4, f));
    }

    /** The qualifiers' product: the heaviest in full, each further one by its square root. */
    public static double qualifiers(Deed d) {
        List<Qualifier> h = d.heaviest();
        double f = 1;
        for (int i = 0; i < h.size(); i++) f *= i == 0 ? h.get(i).weight : Math.sqrt(h.get(i).weight);
        return f;
    }

    /** What the score is made of, for the test command and the Research page's hover. */
    public record Score(double base, double threat, double qualifiers, double novelty, double inquiry, double legitimacy, int party) {
        public double total() {
            return base * threat * qualifiers * novelty * inquiry * legitimacy / Math.max(1, party);
        }

        public Grade grade() {
            return Grade.of(total());
        }
    }

    /**
     * @param novelty  0..1 from {@link Novelty}
     * @param inquiry  whether it lies on one of the doer's lines of inquiry
     */
    public static Score score(Deed d, double novelty, boolean inquiry) {
        return new Score(d.base(), threat(d.targetLevel(), d.playerLevel()), qualifiers(d), novelty, inquiry ? INQUIRY : 1,
                d.legitimacy(), d.party());
    }
}
