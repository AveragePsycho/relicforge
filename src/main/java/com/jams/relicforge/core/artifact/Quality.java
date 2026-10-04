package com.jams.relicforge.core.artifact;

import java.util.Locale;

/**
 * How well a piece was made (the forge workshop sets it in step 4; drops roll it). It scales every
 * number on the piece, and a Masterwork or Perfect piece holds one more affix.
 */
public enum Quality {
    FLAWED(25), PLAIN(45), FINE(25), MASTERWORK(5), PERFECT(0);

    /** How often a drop comes out this well made (Perfect only from the forge). */
    public final int dropWeight;

    Quality(int dropWeight) {
        this.dropWeight = dropWeight;
    }

    /** 0.85 for Flawed up to 1.15 for Perfect. */
    public double scale() {
        return 0.85 + 0.3 * ordinal() / (values().length - 1.0);
    }

    public int bonusAffixes() {
        return ordinal() >= MASTERWORK.ordinal() ? 1 : 0;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Quality byId(String id) {
        for (Quality q : values()) if (q.id().equals(id)) return q;
        return PLAIN;
    }
}
