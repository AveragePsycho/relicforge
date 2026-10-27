package com.jams.relicforge.core;

import com.jams.relicforge.core.interstice.Plating;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** End step 6: the Blight's plating on the Strands. */
class IntersticePlatingTest {

    @Test
    void theFrontFollowsStrainSlowlyAndNeverJumps() {
        assertEquals(0, Plating.target(0));
        assertEquals(Plating.MAX_HOPS, Plating.target(10_000));
        double t = Plating.target(80);
        assertTrue(t > 1.5 && t < 2.5, "strain 80 reaches about two Strands out: " + t);
        // From nothing, half a Strand a day: four days to reach two.
        double f = Plating.step(0, t, Plating.DAY);
        assertEquals(0.5, f, 1e-9);
        assertEquals(t, Plating.step(0, t, 30 * Plating.DAY), 1e-9);
        // Back down slower than up, never past the target.
        assertEquals(1.75, Plating.step(2, 0, Plating.DAY), 1e-9);
        assertEquals(1.0, Plating.step(2, 1, 30 * Plating.DAY), 1e-9);
    }

    @Test
    void theAnnexRoadIsAlwaysPlatedAndTheRestCreepsOutFromIt() {
        for (long seed : new long[] {1, 42, 9_000_001}) {
            StrandWeb web = StrandWeb.of(seed);
            Map<Long, Plating.Reach> reaches = Plating.reaches(web);
            int road = 0, first = 0;
            for (StrandWeb.Strand s : web.strandsAround(0, 0, 8)) {
                Plating.Reach r = reaches.get(s.id);
                if (s.room == Room.ANNEX) {
                    assertNotNull(r);
                    assertEquals(0, r.hop(), "the Annex's own Strand");
                    road++;
                    for (int k = 0; k < Plating.segments(s); k++) assertTrue(Plating.plated(s, r, k, 0), "plated end to end");
                } else if (r != null) {
                    assertTrue(r.hop() >= 1 && r.hop() <= Plating.MAX_HOPS);
                    if (r.hop() == 1) first++;
                    // Nothing on it with no front; all of it with a full one.
                    for (int k = 0; k < Plating.segments(s); k++) {
                        assertFalse(Plating.plated(s, r, k, 0));
                        assertTrue(Plating.plated(s, r, k, r.hop()));
                    }
                }
            }
            assertTrue(road >= 1, "the Annex has a road");
            assertTrue(first >= 3, "the Knot's other Strands are one out: " + first);
        }
    }

    @Test
    void halfAStrandIsPlatedFromItsNearerEnd() {
        StrandWeb web = StrandWeb.of(7);
        Map<Long, Plating.Reach> reaches = Plating.reaches(web);
        StrandWeb.Strand s = null;
        for (StrandWeb.Strand t : web.strandsAround(0, 0, 8)) {
            Plating.Reach r = reaches.get(t.id);
            if (r != null && r.hop() == 1 && Plating.segments(t) >= 10) s = t;
        }
        assertNotNull(s);
        Plating.Reach r = reaches.get(s.id);
        int n = Plating.segments(s), near = r.fromLow() ? 0 : n - 1, far = r.fromLow() ? n - 1 : 0;
        assertTrue(Plating.plated(s, r, near, 0.5), "the end by the road");
        assertFalse(Plating.plated(s, r, far, 0.5), "not the far end yet");
        int plated = 0;
        for (int k = 0; k < n; k++) if (Plating.plated(s, r, k, 0.5)) plated++;
        assertTrue(Math.abs(plated - n / 2.0) <= 1.5, plated + " of " + n);
    }

    @Test
    void segmentsCarryTheirKnotsAndStayCleanForTheirGrace() {
        StrandWeb web = StrandWeb.of(3);
        StrandWeb.Strand s = web.strandsAround(0, 0, 3).get(0);
        for (int k = 0; k < Plating.segments(s); k++) {
            for (int u : Plating.knots(s, k)) assertEquals(k, Plating.segAt(s, u));
            if (Plating.segTo(s, k) - Plating.segFrom(s, k) + 1 == Plating.SEG) assertEquals(Plating.KNOTS, Plating.knots(s, k).size());
        }
        assertEquals(-1, Plating.segAt(s, s.uFrom() - 1));
        assertTrue(Plating.standing(true, -1, 100));
        assertFalse(Plating.standing(true, 100, 100 + Plating.GRACE - 1));
        assertTrue(Plating.standing(true, 100, 100 + Plating.GRACE));
        assertFalse(Plating.standing(false, -1, 100));
        assertEquals(1, Plating.fraction(0, 0));
    }
}
