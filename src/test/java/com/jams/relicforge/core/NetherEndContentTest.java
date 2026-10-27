package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Errands;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.core.interstice.UpStrand;
import com.jams.relicforge.core.rune.works.GrandRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Nether/End step 7: the content packages' rules (conditions, errands, Breach targets, the Strand that goes up). */
class NetherEndContentTest {

    @Test
    void theNewConditionsAreKnownWords() {
        assertNull(Conditions.problem(Map.of("idle_for", 8)));
        assertNull(Conditions.problem(Map.of("world", "plant")));
        assertNull(Conditions.problem(Map.of("self", "in_transit")));
        assertNotNull(Conditions.problem(Map.of("idle_for", "long")));
    }

    @Test
    void theLedgerPostsFibreEveryDayAndPlatingByStrand() {
        for (long day = 0; day < 20; day++) {
            List<Board.Offer> fibre = Errands.daily(day, 7).stream().filter(o -> o.kind() == QuestKind.FIBRE).toList();
            assertEquals(1, fibre.size(), "one fibre errand a day");
            assertTrue(fibre.get(0).goal() >= Errands.FIBRE_BASE);
            assertTrue(fibre.get(0).anywhere());
        }
        Board.Offer o = Errands.plating(3, 1234L, "the Mall", 100, 90, -40, 1);
        assertEquals(QuestKind.PLATING, o.kind());
        assertEquals("minecraft:the_end", o.dim());
        assertEquals(Errands.PLATING_SEGMENTS, o.goal());
        assertEquals("Plating on the Strand to the Mall", Errands.name(o));
        assertTrue(Errands.end(QuestKind.FIBRE) && Errands.end(QuestKind.PLATING) && !Errands.nether(QuestKind.PLATING));
        // A different day, a different errand (taken ones stand on their own).
        assertNotEquals(o.target(), Errands.plating(4, 1234L, "the Mall", 100, 90, -40, 1).target());
    }

    @Test
    void theBreachEngineOpensOntoThePlantAndTheInterstice() {
        assertEquals("plant", GrandRules.breachPlace(null, false, "pressure_core"));
        assertEquals("interstice", GrandRules.breachPlace(null, false, "lattice_filings"));
        assertEquals("annex", GrandRules.breachPlace(null, true, "pressure_core"));
        assertEquals("lobby", GrandRules.breachPlace("lobby", false, "name_badge"));
        Random r = new Random(5);
        for (int i = 0; i < 50; i++) {
            List<String> plant = GrandRules.breachDraw("plant", null, r), web = GrandRules.breachDraw("interstice", null, r);
            assertTrue(plant.stream().filter("mainsteel_plate"::equals).count() >= 3, plant.toString());
            assertTrue(web.stream().filter("strand_fibre"::equals).count() >= 3, web.toString());
            assertFalse(plant.contains("blight_ichor") || web.contains("blight_ichor"));
        }
    }

    @Test
    void oneStrandGoesUpToAStumpWithFourSockets() {
        for (long seed : new long[] {1, 42, 9_000_001}) {
            StrandWeb web = StrandWeb.of(seed);
            UpStrand.Plan p = UpStrand.of(web);
            assertEquals(p, UpStrand.of(StrandWeb.of(seed)), "the same for the same world");
            assertEquals(1, Math.abs(p.dx()) + Math.abs(p.dz()), "straight out along one axis");
            assertEquals(UpStrand.TOP, p.tip()[1]);
            // Draw it chunk by chunk over its whole run: every block inside the chunk drawing it, four sockets.
            int[] tip = p.tip();
            int x0 = Math.min(p.x(), tip[0]) - 40, x1 = Math.max(p.x(), tip[0]) + 40, z0 = Math.min(p.z(), tip[2]) - 40, z1 = Math.max(p.z(), tip[2]) + 40;
            Set<String> blocks = new HashSet<>();
            List<int[]> sockets = new ArrayList<>();
            int[] fibre = {0}, high = {Integer.MIN_VALUE};
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                    int bx0 = cx << 4, bz0 = cz << 4;
                    SeamPlan.BlockSink sink = (x, y, z, state, soft) -> {
                        assertTrue(x >= bx0 && x <= bx0 + 15 && z >= bz0 && z <= bz0 + 15, "outside its chunk");
                        assertTrue(soft, "never over something solid");
                        assertTrue(y < 256, "under the End's ceiling");
                        assertTrue(blocks.add(x + "," + y + "," + z), "drawn once");
                        if (state.contains("coral")) {
                            fibre[0]++;
                            high[0] = Math.max(high[0], y);
                        }
                        if (state.contains("chiseled")) sockets.add(new int[] {x, y, z});
                    };
                    UpStrand.draw(p, web.webSeed(), bx0, bz0, bx0 + 15, bz0 + 15, sink);
                }
            }
            assertTrue(fibre[0] > UpStrand.RUN * 2, "a whole run of fibre: " + fibre[0]);
            assertTrue(high[0] >= UpStrand.TOP - 4, "it climbs to the top: " + high[0]);
            assertEquals(4, sockets.size(), "four sockets in the first ring");
        }
    }

    @Test
    void farChunksHoldNoneOfIt() {
        StrandWeb web = StrandWeb.of(3);
        UpStrand.Plan p = UpStrand.of(web);
        assertFalse(UpStrand.touches(p, 100_000, 100_000, 100_015, 100_015));
        assertTrue(UpStrand.touches(p, p.x() - 4, p.z() - 4, p.x() + 4, p.z() + 4));
    }
}
