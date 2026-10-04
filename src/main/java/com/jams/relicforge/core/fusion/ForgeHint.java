package com.jams.relicforge.core.fusion;

import java.util.Locale;

/**
 * What the forge station tells the player while they infuse: the book's smells, graded.
 * Structural problems are reported before any mana is spent; infusion is read as a band of
 * how far it sits from the hidden sweet spot, without ever revealing the target itself.
 */
public enum ForgeHint {
    EMPTY(false),
    // Structural: sealing would fail no matter the infusion.
    UNSTABLE(false),
    DESTABILIZED(false),
    PARTIAL_FORMATION(false),
    // Infusion bands.
    FAR_UNDER(true),
    UNDER(true),
    READY(true),
    OVER(true),
    FAR_OVER(true);

    /** False when the inputs themselves are the problem, so infusing is pointless. */
    public final boolean infusable;

    ForgeHint(boolean infusable) {
        this.infusable = infusable;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Grades a report. Deviation is (infused - target) / (target * tolerance): inside +/-1 seals
     * cleanly. The "under" band starts at -3 so the player gets a warning that they're close.
     */
    public static ForgeHint of(ForgeEvaluator.Report report) {
        return switch (report.outcome()) {
            case UNSTABLE -> UNSTABLE;
            case DESTABILIZED -> DESTABILIZED;
            case PARTIAL_FORMATION -> PARTIAL_FORMATION;
            default -> {
                double d = report.deviation();
                if (d < -3) yield FAR_UNDER;
                if (d < -1) yield UNDER;
                if (d <= 1) yield READY;
                if (d <= 2.5) yield OVER;
                yield FAR_OVER;
            }
        };
    }

    // --- dial --------------------------------------------------------------------------------

    public static final int DIAL_MAX = 100;

    /** Mana per second the dial pours in: from a trickle (2/s) for fine work to a flood (40/s). */
    public static double flowPerSecond(int dial) {
        int d = Math.max(0, Math.min(DIAL_MAX, dial));
        return 2 + d * 0.38;
    }
}
