package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.workshop.BalanceGame;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.GrindGame;
import com.jams.relicforge.core.workshop.LatheGame;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.StitchGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Expandable stations (Jams 2026-11-07, E1-E8 all A): bodies, part slots, and what each part changes in its game. */
class ExpandableStationsTest {
    private static Rig rig(String station, int size, int grade, Map<String, Integer> parts) {
        return new Rig(station, size, grade, parts);
    }

    @Test
    void gradeSetsSlotsAndLevelIsBasePlusOnePerTwoParts() {
        assertEquals(2, StationBody.slots(1));
        assertEquals(4, StationBody.slots(3));
        assertEquals(6, StationBody.slots(5));
        assertEquals(0, StationBody.level(0, 4), "no footing, no station");
        assertEquals(1, StationBody.level(1, 0));
        assertEquals(2, StationBody.level(1, 2));
        assertEquals(2, StationBody.level(1, 6), "a Crude station counts only its two slots");
        assertEquals(4, StationBody.level(3, 4));
        assertEquals(5, StationBody.level(5, 6));
    }

    @Test
    void footingGradeIsWhatThreeInFourMeet() {
        assertEquals(5, StationBody.grade(List.of(5, 5, 5, 3)));
        assertEquals(3, StationBody.grade(List.of(5, 5, 3, 1)), "two resonant of four isn't three in four");
        assertEquals(0, StationBody.grade(List.of(0, 0, 1)));
        assertEquals(0, StationBody.grade(List.of()));
    }

    @Test
    void assembleCountsNearestFirstWithinCapsAndSlots() {
        StationBody.Spec mill = StationBody.of("grindstone_mill");
        // A one-block mill has no room on its axle for a second wheel.
        Rig lone = StationBody.assemble(mill, 1, 3, List.of("wheel", "wheel", "treadle"));
        assertEquals(0, lone.count("wheel"));
        assertTrue(lone.has("treadle"));
        Rig long3 = StationBody.assemble(mill, 3, 3, List.of("wheel", "wheel", "wheel", "treadle", "drip_cooler", "water_wheel"));
        assertEquals(2, long3.count("wheel"), "wheels count up to the frame's length less one");
        assertEquals(4, long3.partCount(), "a Tempered mill carries four parts");
        assertFalse(long3.has("water_wheel"), "the farthest part is the one left out");
        assertNull(mill.part("horn"), "an anvil's part is nothing to a mill");
        assertEquals(StationBody.assemble(mill, 3, 1, List.of("treadle", "brace")).partCount(), 2);
    }

    @Test
    void rigRoundTripsAndNotesNeverCountAsParts() {
        Rig r = rig("forge_anvil", 3, 5, Map.of("horn", 1, "hammer_rack", 2)).with(ShapeGame.Anvil.STRIKER, 1);
        Rig back = Rig.decode(r.encode());
        assertEquals(r.station(), back.station());
        assertEquals(3, back.size());
        assertEquals(2, back.count("hammer_rack"));
        assertTrue(back.has(ShapeGame.Anvil.STRIKER));
        assertEquals(3, back.partCount());
        assertEquals(Rig.NONE, Rig.decode("garbage"));
        assertEquals(Rig.NONE, Rig.decode(""));
    }

    // --- the anvil -----------------------------------------------------------------------------

    @Test
    void longPieceOnAShortBedMovesHalfAtItsEnd() {
        ShapeGame.Anvil shortBed = ShapeGame.Anvil.of(rig("forge_anvil", 1, 1, Map.of()));
        ShapeGame.Anvil longBed = ShapeGame.Anvil.of(rig("forge_anvil", 3, 1, Map.of()));
        ShapeGame a = new ShapeGame(ArtifactKind.GREATSWORD, 5, 0.6, 10, 1, 1, shortBed);
        ShapeGame b = new ShapeGame(ArtifactKind.GREATSWORD, 5, 0.6, 10, 1, 1, longBed);
        assertEquals(ShapeGame.GX / 3, a.overhang());
        assertEquals(ShapeGame.GX, b.overhang());
        // Strike the thickest metal past the short bed's end, the same blow on both.
        int ti = a.overhang(), tj = 0;
        for (int i = a.overhang(); i < ShapeGame.GX; i++) for (int j = 0; j < ShapeGame.GY; j++) if (a.thickness(i, j) > a.thickness(ti, tj)) { ti = i; tj = j; }
        double t0 = a.thickness(ti, tj);
        a.strike(new ShapeGame.Strike(10, ti + 0.5, tj + 0.5, 0.8));
        b.strike(new ShapeGame.Strike(10, ti + 0.5, tj + 0.5, 0.8));
        assertTrue(t0 - a.thickness(ti, tj) < t0 - b.thickness(ti, tj), "the overhanging end moves less");
        assertEquals(ShapeGame.GX, new ShapeGame(ArtifactKind.DAGGER, 5, 0.6, 10, 1, 1, shortBed).overhang(), "a dagger fits any bed");
    }

    @Test
    void strokesAndHammersNeedTheirParts() {
        ShapeGame bare = new ShapeGame(ArtifactKind.BLADE, 3, 0.7, 10, 1, 1, ShapeGame.Anvil.BARE);
        ShapeGame.Strike cut = new ShapeGame.Strike(10, 20, 10, 0.3, ShapeGame.Stroke.CUT, ShapeGame.Hammer.SLEDGE);
        bare.strike(cut);
        assertEquals(9, bare.swingsLeft(), "without a hardy a cut is a plain blow, one swing");
        ShapeGame.Anvil full = ShapeGame.Anvil.of(rig("forge_anvil", 2, 5, Map.of("hardy", 1, "hammer_rack", 2, "slack_tub", 1, "horn", 1)));
        ShapeGame g = new ShapeGame(ArtifactKind.BLADE, 3, 0.7, 10, 1, 1, full);
        g.strike(cut);
        assertEquals(8, g.swingsLeft(), "a cut that isn't clean costs a second swing");
        assertEquals(1, g.cuts());
        // The slack tub: one dip, no swing, and the heat comes back.
        double before = g.heatAt(1200);
        assertNull(g.strike(new ShapeGame.Strike(600, 0, 0, 0, ShapeGame.Stroke.DIP, ShapeGame.Hammer.HAND)));
        assertEquals(8, g.swingsLeft());
        assertTrue(g.heatAt(1200) > before);
        assertTrue(g.radius(ShapeGame.Hammer.LIGHT, 0.8) < g.radius(ShapeGame.Hammer.HAND, 0.8), "a light hammer has a small face");
        assertTrue(g.radius(ShapeGame.Hammer.SLEDGE, 0.8) > g.radius(ShapeGame.Hammer.HAND, 0.8), "a sledge a broad one");
        ShapeGame.Anvil struck = ShapeGame.Anvil.of(rig("forge_anvil", 2, 5, Map.of("hammer_rack", 2)).with(ShapeGame.Anvil.STRIKER, 1));
        ShapeGame s = new ShapeGame(ArtifactKind.BLADE, 3, 0.7, 10, 1, 1, struck);
        assertTrue(s.radius(ShapeGame.Hammer.SLEDGE, 0.8) > g.radius(ShapeGame.Hammer.SLEDGE, 0.8), "a striker beside the smith broadens the sledge");
    }

    @Test
    void anvilReplayMatchesLivePlay() {
        ShapeGame.Anvil anvil = ShapeGame.Anvil.of(rig("forge_anvil", 2, 5, Map.of("hardy", 1, "hammer_rack", 2, "slack_tub", 1, "horn", 1)));
        ShapeGame live = new ShapeGame(ArtifactKind.KATANA, 9, 0.5, 12, 1.1, 0.9, anvil);
        List<String> log = new ArrayList<>();
        ShapeGame.Stroke[] strokes = ShapeGame.Stroke.values();
        for (int i = 0; i < 12; i++) {
            ShapeGame.Strike s = new ShapeGame.Strike(20 + i * 20, (i * 7.3) % ShapeGame.GX, 5 + (i * 3.1) % 10, 0.6 + (i % 4) * 0.08,
                    i == 4 ? ShapeGame.Stroke.DIP : strokes[i % 3], ShapeGame.Hammer.values()[i % 3]);
            live.strike(s);
            log.add(s.encode());
        }
        ShapeGame replayed = ShapeGame.replay(ArtifactKind.KATANA, 9, 0.5, 12, 1.1, 0.9, anvil, log);
        assertEquals(live.form(), replayed.form(), 1e-12);
        assertEquals(live.cracks(), replayed.cracks());
        assertEquals("10,300,450,700,0", new ShapeGame.Strike(10, 3, 4.5, 0.7).encode(), "a plain blow: tick, where, lift");
        assertNull(ShapeGame.Strike.decode("10,3,700"), "an old column blow doesn't play on the new anvil");
    }

    // --- the trough ----------------------------------------------------------------------------

    private static List<Integer> pulses() {
        List<Integer> t = new ArrayList<>();
        for (int i = 0; i < 40; i++) t.add(i * 12);
        return t;
    }

    @Test
    void aWarmBathQuenchesSofterAndABareTroughIsTheOldOne() {
        QuenchGame cold = QuenchGame.replay(Medium.WATER, 0.95, 1, pulses(), com.jams.relicforge.core.workshop.Twist.NONE, 1,
                new QuenchGame.Trough(1, false, false, false, 0));
        QuenchGame warm = QuenchGame.replay(Medium.WATER, 0.95, 1, pulses(), com.jams.relicforge.core.workshop.Twist.NONE, 1,
                new QuenchGame.Trough(1, false, false, false, 6));
        QuenchGame old = QuenchGame.replay(Medium.WATER, 0.95, 1, pulses());
        assertEquals(old.score(), cold.score(), 1e-12);
        assertEquals(old.hardness(), cold.hardness(), 1e-12);
        assertTrue(warm.hardness() < cold.hardness(), "a warm bath draws heat slower");
        QuenchGame.Trough oil = QuenchGame.Trough.of(rig("quench_trough", 2, 1, Map.of("oil_cask", 1)));
        assertTrue(oil.tolerance(Medium.OIL) > Medium.OIL.tolerance);
        assertEquals(Medium.WATER.tolerance, oil.tolerance(Medium.WATER), 1e-12);
        QuenchGame.Trough ice = QuenchGame.Trough.of(rig("quench_trough", 1, 1, Map.of("ice_chest", 1)));
        assertTrue(ice.rate(Medium.WATER) > Medium.WATER.rate && ice.tolerance(Medium.WATER) < Medium.WATER.tolerance);
    }

    @Test
    void aHoistOpensTheGapGently() {
        QuenchGame plain = new QuenchGame(Medium.WATER, 0.95, 1, QuenchGame.Trough.BARE);
        QuenchGame hoist = new QuenchGame(Medium.WATER, 0.95, 1, new QuenchGame.Trough(1, false, false, true, 0));
        plain.dip(true);
        hoist.dip(true);
        for (int i = 0; i < 3; i++) {
            plain.tick();
            hoist.tick();
        }
        assertTrue(hoist.gap() < plain.gap());
    }

    // --- the mill ------------------------------------------------------------------------------

    @Test
    void coarseWheelCantTakeAnEdgePastRough() {
        GrindGame.Mill mill = new GrindGame.Mill(false, false, true, 1);
        GrindGame g = new GrindGame(3, mill, 1);
        int angle = (int) Math.round(g.bevel * (GrindGame.ANGLE_STEPS - 1));
        for (int i = 0; i < 400; i++) g.tick(new GrindGame.Input(0, false, true, 8, angle, GrindGame.Grit.COARSE));
        for (int s = 3; s <= 5; s++) assertTrue(g.keen(s) <= GrindGame.Grit.COARSE.cap + 1e-9);
        GrindGame.Input in = new GrindGame.Input(9, true, true, 30, 11, GrindGame.Grit.FINE);
        assertEquals(in, GrindGame.Input.decode(in.encode(), 0));
        assertEquals(GrindGame.Mill.level(4), GrindGame.Mill.of(Rig.NONE, 4), "a station on its level plays as before");
        assertFalse(new GrindGame.Mill(false, false, false, 1).has(GrindGame.Grit.FINE));
    }

    // --- the fitting stations ------------------------------------------------------------------

    @Test
    void latheBedLimitsPartsAndTheScraperNeverCatches() {
        LatheGame.Turner one = LatheGame.Turner.of(rig("lathe", 1, 1, Map.of("tool_rest", 3)), 1);
        assertFalse(one.fits(FittingSlot.HAFT));
        assertTrue(one.fits(FittingSlot.GRIP));
        assertTrue(LatheGame.Turner.level(1).fits(FittingSlot.HAFT), "a lathe on its level turns anything");
        LatheGame g = new LatheGame(4, FittingSlot.GRIP, one, 1);
        for (int i = 0; i < 100; i++) g.tick(new LatheGame.Input(15, true, 5, 0, LatheGame.Chisel.SCRAPER));
        assertEquals(0, g.catches());
        LatheGame.Input in = new LatheGame.Input(4, true, 20, 31, LatheGame.Chisel.PARTING);
        assertEquals(in, LatheGame.Input.decode(in.encode(), 0));
    }

    @Test
    void biggerFrameStitchesMoreHolesAndThreadsAreChosenFirst() {
        StitchGame.Frame big = StitchGame.Frame.of(rig("stitching_frame", 4, 1, Map.of("spool_rack", 2)), 1);
        assertEquals(StitchGame.HOLES + 3, big.holes());
        StitchGame g = new StitchGame(big, 1);
        g.thread(StitchGame.Thread.SILK);
        assertEquals(StitchGame.Thread.SILK, g.thread());
        g.drive(0);
        g.thread(StitchGame.Thread.WAXED);
        assertEquals(StitchGame.Thread.SILK, g.thread(), "the thread is set before the first stitch only");
        assertEquals(StitchGame.HOLES, StitchGame.Frame.level(1).holes(), "a lone frame keeps its ten holes");
    }

    @Test
    void rivetSetsAddRivetsAndCounterweightsAreCounted() {
        PlanishGame.Stand stand = PlanishGame.Stand.of(rig("armourers_stand", 2, 3, Map.of("rivet_set", 2)));
        PlanishGame p = new PlanishGame(2, 0.8, 1, stand);
        assertEquals(6, p.rivetCount());
        for (int i = 0; i < 4; i++) for (int k = 0; k < PlanishGame.STRIKES; k++) p.tap(i * 100 + k * 16, PlanishGame.RIVET + i);
        assertFalse(p.done(), "the extra rivets need peening too");
        assertEquals("stake_dome", PlanishGame.Stand.stakeFor(ArtifactKind.HELMET));
        Rig noted = PlanishGame.Stand.note(rig("armourers_stand", 1, 1, Map.of("stake_dome", 1)), ArtifactKind.HELMET);
        assertTrue(PlanishGame.Stand.of(noted).stake());
        BalanceGame b = new BalanceGame(1, 1, BalanceGame.Beam.of(rig("balance_beam", 5, 1, Map.of("counterweight", 1))));
        double i0 = b.imbalance();
        b.counterweight(1);
        b.counterweight(1);
        assertEquals(i0 + BalanceGame.COUNTERWEIGHT, b.imbalance(), 1e-12, "one counterweight, hung once");
        assertTrue(b.beam.tolerance() < 1);
    }

    @Test
    void kilnPartsLiftTheCeilingAndPushTheBellows() {
        assertEquals(2, StationBody.ceiling(2, 1));
        assertEquals(3, StationBody.ceiling(2, 3), "two blocks of stack past the first lift a level");
        assertEquals(5, StationBody.ceiling(5, 4));
        assertEquals(1, StationBody.pump(1), 1e-12);
        assertTrue(StationBody.pump(3) > StationBody.pump(2));
        assertEquals(StationBody.pump(3), StationBody.pump(9), 1e-12, "three bellows at most");
        assertTrue(StationBody.steadied(4) > 1);
        assertNotNull(StationBody.of("soul_font"));
    }

    // --- the Soul Font's second sacrifice (rf758) ---------------------------------------------------

    @Test
    void aFullRimTakesASecondSacrificeWhoseEchoStacks() {
        assertEquals(1, com.jams.relicforge.core.workshop.SoulRules.sacrifices(9), "a 3x3 rim takes one");
        assertEquals(1, com.jams.relicforge.core.workshop.SoulRules.sacrifices(24), "a rim one short of 5x5 takes one");
        assertEquals(2, com.jams.relicforge.core.workshop.SoulRules.sacrifices(25), "a full 5x5 rim takes two");
        var rare = com.jams.relicforge.core.relic.Rarity.RARE;
        var fabled = com.jams.relicforge.core.relic.Rarity.FABLED;
        assertEquals(fabled, com.jams.relicforge.core.workshop.SoulRules.higher(rare, fabled));
        assertEquals(rare, com.jams.relicforge.core.workshop.SoulRules.higher(rare, null));
        List<Double> lone = com.jams.relicforge.core.workshop.SoulRules.echo(List.of(1.0, 0.5), null);
        assertEquals(0.6, lone.get(0), 1e-9, "one sacrifice echoes at 60%, as before");
        assertEquals(0.3, lone.get(1), 1e-9);
        List<Double> both = com.jams.relicforge.core.workshop.SoulRules.echo(List.of(1.0, 0.5), List.of(1.0, 0.5));
        assertTrue(both.get(0) > lone.get(0), "the same affix on both sacrifices echoes stronger");
        assertTrue(both.get(0) <= 1.0 && both.get(1) <= 0.5, "but never past the better full roll");
        assertEquals(both, com.jams.relicforge.core.workshop.SoulRules.echo(List.of(1.0, 0.5), List.of(1.0, 0.5)));
    }

    // --- co-op partners (Jams 2026-11-07) ------------------------------------------------------------

    @Test
    void aPartnerStandsInForOneMissingPart() {
        Rig trough = rig("quench_trough", 2, 1, Map.of()).with(Rig.PARTNER, 1);
        assertTrue(QuenchGame.Trough.of(trough).hoist(), "a partner on the trough lowers the work like a hoist");
        assertEquals(0, trough.partCount(), "a partner is no part: it takes no slot and lifts no level");
        assertEquals(rig("quench_trough", 2, 1, Map.of()).level(), trough.level());
        assertTrue(GrindGame.Mill.of(rig("grindstone_mill", 1, 1, Map.of()).with(Rig.PARTNER, 1), 1).treadle());
        assertTrue(LatheGame.Turner.of(rig("lathe", 1, 1, Map.of()).with(Rig.PARTNER, 1), 1).treadle());
        assertTrue(StitchGame.Frame.of(rig("stitching_frame", 4, 1, Map.of()).with(Rig.PARTNER, 1), 1).loom());
        assertFalse(StitchGame.Frame.of(rig("stitching_frame", 4, 1, Map.of()), 1).loom(), "alone, the bare frame has no guide");
        Rig round = Rig.decode(trough.encode());
        assertTrue(QuenchGame.Trough.of(round).hoist(), "the partner travels with the rig, so the replay matches");
    }

    /** The Attunement Circle is an expandable station too: flagstones forgive, candles steady, amethyst sings and clashes louder. */
    @Test
    void theAttunementCircleReadsItsBodyAndParts() {
        StationBody.Spec spec = StationBody.of("resonance_altar");
        assertNotNull(spec);
        assertTrue(spec.under());
        assertTrue(spec.part("candles").room() && spec.part("amethyst").room());
        Rig rig = StationBody.assemble(spec, 10, 5, java.util.List.of(), java.util.List.of("candles", "candles", "amethyst"));
        assertEquals(4, rig.level());
        var table = com.jams.relicforge.core.axis.DefaultAxisPool.synergies();
        java.util.List<String> el = java.util.List.of("fire", "ice");
        var bare = new com.jams.relicforge.core.workshop.ResonanceGame(el, table, 1, 7);
        var built = new com.jams.relicforge.core.workshop.ResonanceGame(el, table, 1, 7).circle(rig);
        assertEquals(bare.tolerance * 1.18, built.tolerance, 1e-9, "nine flagstones under the altar");
        for (int t = 0; t < 120; t++) {
            bare.tick();
            built.tick();
        }
        assertTrue(built.strain() < bare.strain(), "candles slow the strain");
    }
}
