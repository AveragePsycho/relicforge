package com.jams.relicforge.core;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.Weave;
import com.jams.relicforge.core.workshop.WireGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Expandable stations (E8): the Jeweller's, Wire and Inlay Benches built out with bodies and parts. */
class RelicBenchPartsTest {
    private static Rig rig(String station, int size, Map<String, Integer> parts) {
        return new Rig(station, size, 5, parts);
    }

    @Test
    void theBenchesHaveBodiesAndTheirParts() {
        for (String s : List.of("jewellers_bench", "wire_bench", "inlay_bench")) {
            StationBody.Spec spec = StationBody.of(s);
            assertNotNull(spec, s);
            assertNotNull(spec.part("brace"), s + " takes a brace");
        }
        assertEquals(3, StationBody.of("jewellers_bench").maxSize());
        assertEquals(5, StationBody.of("wire_bench").maxSize());
        assertEquals(3, StationBody.of("inlay_bench").part("bookshelf").max());
    }

    @Test
    void everyPartHasABlockOnItsGuidePage() {
        for (StationBody.Spec spec : StationBody.SPECS.values())
            for (StationBody.Part p : spec.parts())
            {
                assertTrue(com.jams.relicforge.core.guide.visual.StationViewer.PART_ITEMS.containsKey(p.id()), spec.station() + " part " + p.id());
                assertTrue(TestLang.has("guide.relicforge.part." + p.id()) && TestLang.has("guide.relicforge.part." + p.id() + ".does"), "lang for " + p.id());
            }
        for (String station : com.jams.relicforge.core.guide.visual.StationViewer.STATIONS)
            assertTrue(TestLang.has("guide.relicforge.part.body." + station), "lang for " + station + "'s body");
    }

    @Test
    void everyExampleBuildCountsEveryPartItShows() {
        for (String station : com.jams.relicforge.core.guide.visual.StationViewer.STATIONS) {
            assertNotNull(StationBody.of(station), station);
            for (int g = 0; g < 3; g++) {
                var ex = com.jams.relicforge.core.guide.visual.StationViewer.example(station, g);
                Rig rig = ex.rig();
                for (var e : ex.parts().entrySet())
                    assertEquals(e.getValue().intValue(), rig.count(e.getKey()), station + " " + g + " " + e.getKey());
                assertTrue(rig.partCount() >= Math.min(2, StationBody.slots(ex.grade())), station + " " + g + " shows parts");
                assertTrue(rig.partCount() <= StationBody.slots(ex.grade()), station + " " + g + " within its footing's slots");
                java.util.Set<String> at = new java.util.HashSet<>();
                for (var b : ex.blocks()) assertTrue(at.add(b.x() + "," + b.y() + "," + b.z()), station + " " + g + " two blocks at " + b);
            }
        }
    }

    // --- the Jeweller's Bench -----------------------------------------------------------------

    @Test
    void theBoardHoldsLargerStonesAsItGrows() {
        FacetGame.Lapidary one = FacetGame.Lapidary.of(rig("jewellers_bench", 1, Map.of()), 1);
        FacetGame.Lapidary three = FacetGame.Lapidary.of(rig("jewellers_bench", 3, Map.of()), 1);
        FacetGame small = new FacetGame(3, 1, 1.0, new boolean[5], one), big = new FacetGame(3, 1, 1.0, new boolean[5], three);
        assertFalse(small.blind(2));
        assertTrue(small.blind(3), "a 5-part relic on one section: its last faces are cut blind");
        assertFalse(big.blind(4));
        assertEquals(5, FacetGame.Lapidary.of(rig("jewellers_bench", 2, Map.of()), 1).holds());
        // Before stations were built out, a bench showed every face.
        assertFalse(new FacetGame(3, 1, 1.0, new boolean[6]).blind(5));
    }

    @Test
    void theCleavingBlockAllowsTheRecutAtAnyGrade() {
        boolean[] rc = {true, true, false};
        FacetGame bare = new FacetGame(9, 5, 1.0, rc, FacetGame.Lapidary.of(rig("jewellers_bench", 1, Map.of()), 5));
        FacetGame cleaver = new FacetGame(9, 1, 1.0, rc, FacetGame.Lapidary.of(rig("jewellers_bench", 1, Map.of("cleaving_block", 1)), 1));
        assertFalse(bare.canRecut(), "no cleaving block: no recut, whatever the level");
        assertTrue(cleaver.canRecut());
        // Off the old ladder, level 2 still allows it.
        assertTrue(new FacetGame(9, 2, 1.0, rc).canRecut());
    }

    @Test
    void theAnglePlateTurnsInHalfSteps() {
        FacetGame.Lapidary plate = FacetGame.Lapidary.of(rig("jewellers_bench", 1, Map.of("angle_plate", 1)), 1);
        assertEquals(FacetGame.ANGLE_STEPS * 2, plate.steps());
        FacetGame g = new FacetGame(4, 1, 1.0, new boolean[3], plate);
        int step = (int) Math.round(g.grain(0) / (180.0 / plate.steps())) % plate.steps();
        assertTrue(g.error(0, step) <= 180.0 / plate.steps() / 2 + 1e-9);
        g.strike(step, false);
        assertFalse(g.chipped(0));
        assertEquals(List.of("C0:" + step), g.encode());
        assertEquals(g.cleave(0), FacetGame.replay(4, 1, 1.0, new boolean[3], plate, g.encode()).cleave(0), 1e-12);
    }

    @Test
    void theLapsTradeSpeedAgainstForgiveness() {
        FacetGame.Lapidary laps = FacetGame.Lapidary.of(rig("jewellers_bench", 1, Map.of("iron_lap", 1, "felt_buff", 1)), 1);
        FacetGame g = new FacetGame(8, 1, 1.0, new boolean[3], laps);
        // The iron lap climbs faster; the felt buff tops out lower but forgives a long hold.
        assertTrue(g.shine(0, 60, FacetGame.Lap.IRON) > g.shine(0, 60, FacetGame.Lap.PLAIN));
        double over = FacetGame.PEAK + 0.3;
        assertTrue(g.grindScore(over, FacetGame.Lap.FELT) > g.grindScore(over, FacetGame.Lap.PLAIN));
        assertTrue(g.grindScore(over, FacetGame.Lap.IRON) < g.grindScore(over, FacetGame.Lap.PLAIN));
        assertTrue(g.grindScore(FacetGame.Lap.FELT.peak, FacetGame.Lap.FELT) < 1);
        // Tab cycles the laps the bench has; a bench without them stays on the plain lap.
        assertEquals(FacetGame.Lap.IRON, laps.next(FacetGame.Lap.PLAIN));
        assertEquals(FacetGame.Lap.FELT, laps.next(FacetGame.Lap.IRON));
        assertEquals(FacetGame.Lap.PLAIN, FacetGame.Lapidary.level(1).next(FacetGame.Lap.PLAIN));
        // The lap is logged and replayed; a lap the bench hasn't is ground on the plain one.
        g.strike(0, false);
        g.grind(70, FacetGame.Lap.IRON);
        assertTrue(g.encode().get(1).endsWith(":i"));
        assertEquals(g.grindOf(0), FacetGame.replay(8, 1, 1.0, new boolean[3], laps, g.encode()).grindOf(0), 1e-12);
        FacetGame plain = FacetGame.replay(8, 1, 1.0, new boolean[3], FacetGame.Lapidary.level(1), g.encode());
        assertEquals(plain.grindScore(plain.shine(0, 70)), plain.grindOf(0), 1e-12);
    }

    // --- the Wire Bench -----------------------------------------------------------------------

    private static WireGame drawSteady(WireGame g) {
        while (!g.done()) g.tick(g.tension() < 0.66, false);
        return g;
    }

    @Test
    void platesAddDiesAndALongRunGivesMoreSpools() {
        WireGame.Drawbench lone = WireGame.Drawbench.of(rig("wire_bench", 1, Map.of()), 5);
        WireGame.Drawbench built = WireGame.Drawbench.of(rig("wire_bench", 5, Map.of("draw_plate", 2)), 1);
        assertEquals(3, lone.dies(), "a lone core draws through its own plate only");
        assertEquals(5, built.dies());
        assertEquals(1, lone.spools());
        assertEquals(2, WireGame.Drawbench.of(rig("wire_bench", 4, Map.of()), 1).spools());
        assertEquals(3, built.spools());
        WireGame g = drawSteady(new WireGame(11, 1, 1.0, built));
        assertEquals(5, g.die());
        assertEquals(g.score(), WireGame.replay(11, 1, 1.0, built, g.encode()).score(), 1e-12);
        // Off the old ladder, the level still sets the dies.
        assertEquals(WireGame.dies(4), new WireGame(1, 4, 1.0).dies);
    }

    @Test
    void theFurnaceAllowsTheAnneal() {
        WireGame without = new WireGame(5, 5, 1.0, WireGame.Drawbench.of(rig("wire_bench", 2, Map.of()), 5));
        WireGame with = new WireGame(5, 1, 1.0, WireGame.Drawbench.of(rig("wire_bench", 2, Map.of("annealing_furnace", 1)), 1));
        for (WireGame g : List.of(without, with)) {
            while (g.die() < 1) g.tick(g.tension() < 0.66, false);
            g.tick(false, true);
        }
        assertFalse(without.annealing());
        assertTrue(with.annealing());
    }

    @Test
    void theRatchetHoldsTensionButASnapLosesTheDie() {
        WireGame.Drawbench ratchet = WireGame.Drawbench.of(rig("wire_bench", 2, Map.of("ratchet", 1)), 1);
        WireGame g = new WireGame(7, 1, 1.0, ratchet);
        for (int i = 0; i < 10; i++) g.tick(true, false);
        double held = g.tension();
        g.tick(false, false);
        assertEquals(held, g.tension(), 1e-12, "let go: the pawl holds it");
        while (g.snaps() == 0 && !g.done()) g.tick(true, false);
        assertEquals(0, g.drawn(), 1e-12, "the snap runs back to the die's start");
    }

    @Test
    void theTallowPotSoftensFlawsButEasesSlower() {
        WireGame.Drawbench tallow = WireGame.Drawbench.of(rig("wire_bench", 2, Map.of("tallow_pot", 1)), 1);
        assertTrue(tallow.jolt() < WireGame.Drawbench.level(1).jolt());
        assertTrue(tallow.ease() < WireGame.Drawbench.level(1).ease());
        assertEquals(1, WireGame.Drawbench.of(rig("wire_bench", 4, Map.of()), 1).extraFlaws());
        assertEquals(0, WireGame.Drawbench.of(rig("wire_bench", 3, Map.of()), 1).extraFlaws());
    }

    // --- the Inlay Bench ----------------------------------------------------------------------

    private static RuneScript.Glyph glyph(int slot, RuneScript.Mode mode) {
        return new RuneScript.Glyph(slot, "r", "c", "LL", mode, false);
    }

    @Test
    void bookshelvesLengthenTheGlimpseAndTheBookGuidesOneRune() {
        RuneScript.Desk shelves = RuneScript.Desk.of(rig("inlay_bench", 1, Map.of("bookshelf", 3)));
        assertTrue(shelves.glimpse(Rarity.RARE, false) > RuneScript.glimpse(Rarity.RARE, false));
        assertEquals(RuneScript.glimpse(Rarity.RARE, false), RuneScript.Desk.NONE.glimpse(Rarity.RARE, false));
        List<RuneScript.Glyph> script = new ArrayList<>(List.of(glyph(0, RuneScript.Mode.GUIDED), glyph(0, RuneScript.Mode.MEMORY),
                glyph(1, RuneScript.Mode.MEMORY)));
        RuneScript.Desk book = RuneScript.Desk.of(rig("inlay_bench", 1, Map.of("rune_book", 1)));
        assertEquals(1, RuneScript.book(script, book));
        assertEquals(RuneScript.Mode.GUIDED, script.get(1).mode());
        assertEquals(RuneScript.Mode.MEMORY, script.get(2).mode(), "only the first");
        assertEquals(-1, RuneScript.book(new ArrayList<>(script), RuneScript.Desk.NONE));
    }

    @Test
    void theTrayAndTheBookRaiseTheOverInscribeBar() {
        RuneScript.Desk tray = RuneScript.Desk.of(rig("inlay_bench", 1, Map.of("copper_tray", 1)));
        assertEquals(RuneScript.TRAY_OVER, tray.over(), 1e-12);
        assertEquals(RuneScript.OVER, RuneScript.Desk.NONE.over(), 1e-12);
        assertTrue(RuneScript.Desk.of(rig("inlay_bench", 1, Map.of("amethyst", 1))).link() > Weave.LINK);
    }

    @Test
    void seatsSwapOnlyNeighboursUpToTheDesk() {
        assertEquals(0, RuneScript.Desk.of(rig("inlay_bench", 1, Map.of())).swaps());
        assertEquals(2, RuneScript.Desk.of(rig("inlay_bench", 3, Map.of())).swaps());
        assertArrayEquals(new int[]{1, 0, 2, 3}, Weave.seat(4, "0-1", 1));
        assertArrayEquals(new int[]{0, 1, 2, 3}, Weave.seat(4, "0-2", 2), "not side by side: ignored");
        assertArrayEquals(new int[]{3, 1, 2, 0}, Weave.seat(4, "3-0", 1), "round the ring");
        assertArrayEquals(new int[]{1, 0, 2, 3}, Weave.seat(4, "0-1,2-3", 1), "only as many as the desk allows");
        // Seating two partners side by side makes them sing; the weave comes back slot by slot.
        List<Weave.Aspect> ring = Arrays.asList(Weave.Aspect.MIGHT, Weave.Aspect.WARD, Weave.Aspect.RITE, Weave.Aspect.FLOW);
        List<Double> plain = Weave.weave(ring);
        List<Double> seated = Weave.seated(ring, Weave.seat(4, "1-2", 1), Weave.LINK);
        double before = 0, after = 0;
        for (double d : plain) before += d;
        for (double d : seated) after += d;
        assertTrue(after > before, before + " -> " + after);
        assertEquals(plain, Weave.seated(ring, Weave.seat(4, "", 2), Weave.LINK));
    }
}
