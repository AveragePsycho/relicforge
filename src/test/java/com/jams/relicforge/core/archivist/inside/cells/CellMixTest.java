package com.jams.relicforge.core.archivist.inside.cells;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.cells.CellMix.Kind;
import org.junit.jupiter.api.Test;

import java.util.Random;

/** The spawners' mix of cells (I4A): Swarmers first and most, a Scribe and a Mender early, the rest capped. */
class CellMixTest {
    private static int[] fill(boolean gold, boolean mender, int n, long seed) {
        Random r = new Random(seed);
        int[] have = new int[Kind.values().length];
        for (int i = 0; i < n; i++) {
            Kind k = CellMix.next(have, mender || have[Kind.MENDER.ordinal()] > 0, gold, r.nextDouble(), r.nextDouble());
            have[k.ordinal()]++;
        }
        return have;
    }

    @Test
    void aBlightedSpawnerStartsWithASwarmerThenItsScribeThenAMender() {
        int[] have = new int[Kind.values().length];
        assertEquals(Kind.SWARMER, CellMix.next(have, false, false, 0.9, 0.9));
        have[Kind.SWARMER.ordinal()]++;
        assertEquals(Kind.SCRIBE, CellMix.next(have, false, false, 0.9, 0.9));
        have[Kind.SCRIBE.ordinal()]++;
        assertEquals(Kind.MENDER, CellMix.next(have, false, false, 0.9, 0.9));
        assertNotEquals(Kind.MENDER, CellMix.next(have, true, false, 0.9, 0.9), "one Mender a district");
    }

    @Test
    void capsHoldAndSwarmersAreMost() {
        for (long seed = 0; seed < 50; seed++) {
            int[] have = fill(false, false, 10, seed);
            assertEquals(1, have[Kind.SCRIBE.ordinal()]);
            assertEquals(1, have[Kind.MENDER.ordinal()]);
            assertTrue(have[Kind.LANCER.ordinal()] <= CellMix.MAX_LANCERS);
            assertTrue(have[Kind.MARKER.ordinal()] <= CellMix.MAX_MARKERS);
            assertTrue(have[Kind.ENGULFER.ordinal()] <= CellMix.MAX_ENGULFERS);
            assertTrue(have[Kind.SWARMER.ordinal()] >= 2);
        }
    }

    @Test
    void goldSpawnersPutOutFightersOnly() {
        for (long seed = 0; seed < 50; seed++) {
            int[] have = fill(true, false, 8, seed);
            assertEquals(0, have[Kind.SCRIBE.ordinal()]);
            assertEquals(0, have[Kind.MENDER.ordinal()]);
        }
    }
}
