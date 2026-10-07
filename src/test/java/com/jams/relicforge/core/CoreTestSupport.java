package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.RelicGenome;

final class CoreTestSupport {
    private CoreTestSupport() {}

    /** Null if every entry of the relic fits the tags before it, else the first that doesn't ({@link Coherence}). */
    static String firstIncoherence(AxisPool pool, RelicGenome g) {
        return Coherence.firstIncoherence(pool, g);
    }
}
