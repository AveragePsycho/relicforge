package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.BalanceGame;
import com.jams.relicforge.core.workshop.CastGame;
import com.jams.relicforge.core.workshop.Finish;
import com.jams.relicforge.core.workshop.GrindGame;
import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.core.workshop.SoulRules;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf750: the forging rework's rules (station levels, the cast, the anvil's shaping, the Soul Font). */
class ForgingReworkTest {
    @Test
    void levelsNeedTheirGradeAndEveryLowerFixture() {
        assertEquals(0, StationLevel.level(0, true, true, true, true));
        assertEquals(1, StationLevel.level(1));
        assertEquals(2, StationLevel.level(1, true, true, true, true)); // stone holds level 2 at most
        assertEquals(4, StationLevel.level(3, true, true, true, true));
        assertEquals(5, StationLevel.level(5, true, true, true, true));
        assertEquals(2, StationLevel.level(5, true, false, true, true)); // a missing level 3 fixture stops the climb
        assertEquals(WorkshopTier.CRUDE, StationLevel.tier(2));
        assertEquals(WorkshopTier.TEMPERED, StationLevel.tier(3));
        assertEquals(WorkshopTier.RESONANT, StationLevel.tier(5));
        assertEquals(1.0, StationLevel.window(1), 1e-9);
        assertEquals(1.5, StationLevel.window(5), 1e-9);
        assertEquals(10, StationLevel.swings(1));
        assertEquals(16, StationLevel.swings(5));
    }

    @Test
    void kilnHeatCeilingByMaterialRank() {
        assertEquals(1, StationLevel.meltLevel(Rarity.COMMON, 2)); // iron
        assertEquals(2, StationLevel.meltLevel(Rarity.UNCOMMON, 3)); // diamond
        assertEquals(3, StationLevel.meltLevel(Rarity.RARE, 4)); // netherite
        assertEquals(4, StationLevel.meltLevel(Rarity.RARE, 5)); // regalia
        assertEquals(5, StationLevel.meltLevel(Rarity.FABLED, 6)); // Lattice
        assertTrue(StationLevel.melts(3, 3));
        assertFalse(StationLevel.melts(2, 3));
    }

    @Test
    void fontCapsByLevel() {
        assertEquals(Rarity.UNCOMMON, StationLevel.fontCap(1));
        assertEquals(Rarity.RARE, StationLevel.fontCap(2));
        assertEquals(Rarity.FABLED, StationLevel.fontCap(4));
        assertEquals(Rarity.MYTHIC, StationLevel.fontCap(5));
    }

    @Test
    void soulCeilingNeverRaisesAndFollowsTheTable() {
        // Same kind keeps the rank; another kind in the family is one lower; another family isn't similar.
        assertEquals(Rarity.FABLED, SoulRules.ceiling(ArtifactKind.BLADE, ArtifactKind.BLADE, Rarity.FABLED, false));
        assertEquals(Rarity.RARE, SoulRules.ceiling(ArtifactKind.BLADE, ArtifactKind.MACE, Rarity.FABLED, false));
        assertNull(SoulRules.ceiling(ArtifactKind.BLADE, ArtifactKind.HELMET, Rarity.FABLED, false));
        assertNull(SoulRules.ceiling(ArtifactKind.HELMET, ArtifactKind.BOOTS, Rarity.RARE, false)); // armour by slot
        assertEquals(Rarity.FABLED, SoulRules.ceiling(ArtifactKind.HELMET, null, Rarity.FABLED, true)); // a Lattice Ingot

        assertEquals(Rarity.MYTHIC, SoulRules.rarity(Rarity.MYTHIC, Quality.PERFECT, 5));
        assertEquals(Rarity.FABLED, SoulRules.rarity(Rarity.MYTHIC, Quality.FINE, 5));
        assertEquals(Rarity.RARE, SoulRules.rarity(Rarity.RARE, Quality.FINE, 5));
        assertEquals(Rarity.UNCOMMON, SoulRules.rarity(Rarity.RARE, Quality.PLAIN, 5));
        assertEquals(Rarity.COMMON, SoulRules.rarity(Rarity.RARE, Quality.FLAWED, 5));
        assertEquals(Rarity.UNCOMMON, SoulRules.rarity(Rarity.MYTHIC, Quality.PERFECT, 1)); // the font's cap
        assertEquals(Rarity.COMMON, SoulRules.rarity(null, Quality.PERFECT, 5)); // no sacrifice
        for (Rarity ceiling : Rarity.values()) {
            for (Quality q : Quality.values()) {
                assertFalse(SoulRules.rarity(ceiling, q, 5).ordinal() > ceiling.ordinal(), "a sacrifice never raises rarity");
            }
        }
        assertEquals(Rarity.UNCOMMON, SoulRules.outsideRank(true));
        assertEquals(Rarity.COMMON, SoulRules.outsideRank(false));
    }

    @Test
    void castWorksRunTheirOwnOrder() {
        WorkState w = new WorkState();
        w.kind = JobKind.ARTIFACT;
        w.rules = WorkState.CAST_RULES;
        w.lean = "blade";
        List<Stage> seen = new ArrayList<>();
        for (Stage s = w.next(); s != null; s = w.next()) {
            seen.add(s);
            w.scores.put(s, 0.9);
        }
        assertEquals(Stage.CAST_ORDER, seen);
        // A ring has no finishing pass yet: it skips the finish.
        WorkState ring = new WorkState();
        ring.kind = JobKind.ARTIFACT;
        ring.rules = WorkState.CAST_RULES;
        ring.lean = "ring";
        for (Stage s = ring.next(); s != null; s = ring.next()) {
            assertNotEquals(Stage.FINISH, s);
            ring.scores.put(s, 0.9);
        }
        // A relic work on the same rules keeps the old order.
        WorkState relic = new WorkState();
        relic.kind = JobKind.SHARDS;
        relic.rules = WorkState.CAST_RULES;
        assertEquals(Stage.HEAT, relic.next());
        // And an old artifact work too.
        WorkState old = new WorkState();
        old.rules = 1;
        assertEquals(Stage.HEAT, old.next());
    }

    @Test
    void castGradeNeverPromotes() {
        WorkState w = new WorkState();
        w.rules = WorkState.CAST_RULES;
        w.rarity = Rarity.RARE;
        for (Stage s : Stage.CAST_ORDER) w.scores.put(s, 1.0);
        w.integrity = 1;
        Grading.Outcome o = Grading.grade(w);
        assertEquals(Quality.PERFECT, o.quality());
        assertEquals(Rarity.RARE, o.rarity());
        w.cracks = 3;
        assertEquals(2, Grading.grade(w).flaws());
    }

    @Test
    void aSteadyPourFillsCleanAndATrickleSkinsOver() {
        CastGame good = new CastGame(ArtifactKind.BLADE, 1.0);
        while (!good.done()) good.tick(good.tiltFor(good.ideal()));
        assertEquals(1, good.fill(), 1e-9);
        assertEquals(0, good.shuts());
        assertTrue(good.integrity() > 0.9, "integrity " + good.integrity());

        // Held still where the first of the stream went in, the pot throws past the cup as it leans further.
        CastGame still = new CastGame(ArtifactKind.BLADE, 1.0);
        double at = still.steady(still.tiltFor(still.ideal()));
        while (!still.done()) still.tick(still.tiltFor(still.ideal()), at);
        assertTrue(still.missed() > 0.1, "missed " + still.missed());
        assertTrue(still.integrity() < good.integrity());

        CastGame trickle = new CastGame(ArtifactKind.BLADE, 1.0);
        while (!trickle.done()) trickle.tick(0.12);
        assertTrue(trickle.shuts() > 0);
        assertTrue(trickle.integrity() < good.integrity());

        CastGame flood = new CastGame(ArtifactKind.BLADE, 1.0);
        while (!flood.done()) flood.tick(1);
        assertTrue(flood.spill() > 0);
        assertTrue(flood.integrity() < good.integrity());
    }

    @Test
    void pourReplaysFromItsLog() {
        List<int[]> hand = new ArrayList<>();
        CastGame live = new CastGame(ArtifactKind.CHESTPLATE, 1.25);
        for (int i = 0; !live.done(); i++) {
            int[] v = {(i / 10) % 2 == 0 ? 14 : 9, 30 - Math.min(10, i / 6)};
            hand.add(v);
            live.tick(v[0] / (double) CastGame.TILT_STEPS, v[1] / (double) CastGame.X_STEPS);
        }
        CastGame replay = CastGame.replay(ArtifactKind.CHESTPLATE, 1.25, CastGame.decode(CastGame.encode(hand)));
        assertEquals(live.integrity(), replay.integrity(), 1e-9);
        assertEquals(live.missed(), replay.missed(), 1e-12);
        assertEquals(0, CastGame.replay(ArtifactKind.BLADE, 1, List.of()).integrity(), 1e-9); // never poured
    }

    @Test
    void skimmingLiftsPurity() {
        assertEquals(0.85, CastGame.purity(1, 0, 5), 1e-9);
        assertEquals(1.0, CastGame.purity(1, 5, 5), 1e-9);
        int f = CastGame.flecks(42);
        assertTrue(f >= 4 && f <= 7);
    }

    @Test
    void moldsAskForSensibleUnits() {
        for (ArtifactKind k : ArtifactKind.values()) {
            int u = Mold.units(k);
            assertTrue(u >= 3 && u <= 8, k + " takes " + u);
            double[] p = Mold.profile(k);
            assertEquals(Mold.COLUMNS, p.length);
            for (double d : p) assertTrue(d > 0 && d < 1);
        }
    }

    @Test
    void theCastStartsSmallAndBlowsSpreadItToTheOutline() {
        ShapeGame g = new ShapeGame(ArtifactKind.BLADE, 7, 0.5, 16, 1.0, 1.0);
        assertTrue(g.startForm() < 0.65, "the cast comes out short of its outline: " + g.startForm());
        assertEquals(0, g.spill(), 1e-9, "and all inside it");
        // A smith who strikes where the demo's ghost does, cleanly.
        for (int i = 0; !g.done(); i++) {
            double[] a = com.jams.relicforge.core.guide.visual.ForgeShapeDemo.aim(g, 0.8);
            if (a == null) break;
            g.strike(new ShapeGame.Strike(i * 20, a[0], a[1], 0.8));
        }
        assertTrue(g.form() > g.startForm() + 0.2, "form " + g.startForm() + " -> " + g.form());
        assertEquals(0, g.cracks());
    }

    @Test
    void blowsKeepTheMetalAndPushItOutFromUnderTheFace() {
        ShapeGame g = new ShapeGame(ArtifactKind.CHESTPLATE, 7, 1, 10, 1, 1);
        double before = volume(g), under = g.thickness(ShapeGame.GX / 2, ShapeGame.GY / 2);
        g.strike(new ShapeGame.Strike(10, ShapeGame.GX / 2.0 + 0.5, ShapeGame.GY / 2.0 + 0.5, 0.8));
        assertEquals(before, volume(g), 1e-6, "a blow in the middle loses no metal");
        assertTrue(g.thickness(ShapeGame.GX / 2, ShapeGame.GY / 2) < under, "the metal under the face thins");
    }

    private static double volume(ShapeGame g) {
        double v = 0;
        for (int i = 0; i < ShapeGame.GX; i++) for (int j = 0; j < ShapeGame.GY; j++) v += g.thickness(i, j);
        return v;
    }

    @Test
    void coldOrHeavyBlowsCrack() {
        ShapeGame cold = new ShapeGame(ArtifactKind.HAMMER, 3, 1, 10, 1, 0.3);
        cold.strike(new ShapeGame.Strike(0, 20, 10, 1.2)); // heavy on a cool piece
        assertEquals(1, cold.cracks());
        ShapeGame black = new ShapeGame(ArtifactKind.HAMMER, 3, 1, 10, 1, 0.1);
        black.strike(new ShapeGame.Strike(0, 20, 10, 0.8));
        assertEquals(1, black.cracks());
        assertEquals(ShapeGame.Blow.TAP, cold.blow(0.3));
        assertEquals(ShapeGame.Blow.CLEAN, cold.blow(0.75));
        assertEquals(ShapeGame.Blow.WHIFF, cold.blow(0.1));
        assertEquals(ShapeGame.Blow.HEAVY, cold.blow(1.1));
    }

    @Test
    void shapingReplaysFromItsBlows() {
        ShapeGame live = new ShapeGame(ArtifactKind.HELMET, 99, 0.7, 12, 1.25, 0.9);
        List<String> log = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ShapeGame.Strike s = new ShapeGame.Strike(i * 15, (i * 7.3) % ShapeGame.GX, 4 + (i * 3.7) % 12, 0.6 + 0.03 * i);
            log.add(s.encode());
            live.strike(s);
        }
        ShapeGame replay = ShapeGame.replay(ArtifactKind.HELMET, 99, 0.7, 12, 1.25, 0.9, log);
        assertEquals(live.form(), replay.form(), 1e-9);
        assertEquals(live.cracks(), replay.cracks());
        for (int i = 0; i < ShapeGame.GX; i++) for (int j = 0; j < ShapeGame.GY; j++) assertEquals(live.thickness(i, j), replay.thickness(i, j), 1e-9);
    }

    @Test
    void finishingPassesByKind() {
        assertEquals(Finish.EDGE, Finish.of(ArtifactKind.KATANA));
        assertEquals(Finish.EDGE, Finish.of(ArtifactKind.PICKAXE));
        assertEquals(Finish.ARMOR, Finish.of(ArtifactKind.BOOTS));
        assertEquals(Finish.BLUNT, Finish.of(ArtifactKind.MACE));
        assertNull(Finish.of(ArtifactKind.RING));
        assertNull(Finish.of(ArtifactKind.BOW));
    }

    /** A steady smith: wheel cranked, the blade swept end to end at the bevel's angle. */
    private static GrindGame steadyGrind(long seed, boolean dwell) {
        GrindGame g = new GrindGame(seed, 1, 1.0);
        int angle = (int) Math.round(g.bevel * (GrindGame.ANGLE_STEPS - 1));
        for (int t = 0; !g.done(); t++) {
            int x = dwell ? 10 : (t / 3) % GrindGame.X_STEPS;
            g.tick(new GrindGame.Input(12, false, t > 10, x, angle));
        }
        return g;
    }

    @Test
    void anEvenGrindBeatsDwellingInOneSpot() {
        GrindGame even = steadyGrind(5, false), dwell = steadyGrind(5, true);
        assertTrue(even.score() > dwell.score(), even.score() + " vs " + dwell.score());
        assertTrue(dwell.blue() > 0, "dwelling blues the steel");
        assertTrue(even.mean() > 0.6, "keen " + even.mean());
        GrindGame replay = GrindGame.replay(5, 1, 1.0, even.encode());
        assertEquals(even.score(), replay.score(), 1e-9);
        // The wrong angle grinds little; a powered wheel needs no crank.
        GrindGame flat = new GrindGame(5, 1, 1.0), powered = new GrindGame(5, 4, 1.0);
        for (int t = 0; t < 200; t++) {
            flat.tick(new GrindGame.Input(12, false, true, (t / 3) % 32, 0));
            powered.tick(new GrindGame.Input(0, false, true, (t / 3) % 32, (int) Math.round(powered.bevel * 15)));
        }
        assertTrue(powered.mean() > flat.mean());
    }

    @Test
    void planishingOnTheBeatFlattensAndReplays() {
        PlanishGame g = new PlanishGame(11, 0.5, 1.0);
        List<String> log = new ArrayList<>();
        int t = PlanishGame.BEAT;
        for (int i = 0; i < g.dents().size(); i++, t += PlanishGame.BEAT) {
            g.tap(t, i);
            log.add(PlanishGame.encode(t, i));
        }
        for (int r = 0; r < PlanishGame.RIVETS; r++) {
            for (int k = 0; k < PlanishGame.STRIKES; k++, t += PlanishGame.BEAT) {
                g.tap(t, PlanishGame.RIVET + r);
                log.add(PlanishGame.encode(t, PlanishGame.RIVET + r));
            }
        }
        assertTrue(g.done());
        assertEquals(1, g.score(), 1e-9);
        assertEquals(g.score(), PlanishGame.replay(11, 0.5, 1.0, List.of(String.join(";", log))).score(), 1e-9);
        PlanishGame off = new PlanishGame(11, 0.5, 1.0);
        int before = off.dents().size();
        off.tap(PlanishGame.BEAT / 2, 0);
        assertEquals(before + 1, off.dents().size(), "an off-beat tap leaves a new dent");
    }

    @Test
    void aLevelHeadScoresAndOvercuttingCosts() {
        BalanceGame g = new BalanceGame(3, 1.0);
        int side = g.imbalance() > 0 ? 1 : -1;
        int held = (int) Math.round(Math.abs(g.imbalance()) / 0.012);
        g.file(side, held);
        assertTrue(Math.abs(g.imbalance()) < 0.02);
        BalanceGame over = new BalanceGame(3, 1.0);
        over.file(side, held + 30);
        assertTrue(g.balance() > over.balance());
        StringBuilder dress = new StringBuilder();
        for (int k = 0; k < BalanceGame.DRESS_TICKS; k++) dress.append(g.flash(k * BalanceGame.CELLS / BalanceGame.DRESS_TICKS) ? '1' : '0');
        String d = dress.toString();
        g.dress(d);
        assertEquals(1, g.dress(), 1e-9);
        BalanceGame replay = BalanceGame.replay(3, 1.0, List.of("F,0," + side + "," + held + ";D," + d));
        assertEquals(g.score(), replay.score(), 1e-9);
    }

    // --- rf753: fittings, part 1 -------------------------------------------------------------------

    @Test
    void fittingsRoundTripAndSlotsFollowTheKind() {
        com.jams.relicforge.core.workshop.Fitting f = new com.jams.relicforge.core.workshop.Fitting(
                com.jams.relicforge.core.workshop.FittingSlot.GRIP, "minecraft:oak_planks", "", 0.8123);
        assertEquals(f.slot(), com.jams.relicforge.core.workshop.Fitting.decode(f.encode()).slot());
        assertEquals(0.812, com.jams.relicforge.core.workshop.Fitting.decode(f.encode()).quality(), 1e-9);
        assertNull(com.jams.relicforge.core.workshop.Fitting.decode("nonsense"));
        assertTrue(com.jams.relicforge.core.workshop.FittingSlot.of(ArtifactKind.BLADE).contains(com.jams.relicforge.core.workshop.FittingSlot.GUARD));
        assertTrue(com.jams.relicforge.core.workshop.FittingSlot.of(ArtifactKind.HELMET).contains(com.jams.relicforge.core.workshop.FittingSlot.PADDING));
        assertFalse(com.jams.relicforge.core.workshop.FittingSlot.of(ArtifactKind.PICKAXE).contains(com.jams.relicforge.core.workshop.FittingSlot.GEM));
    }

    @Test
    void fittingsLiftTheScoreButEmptySlotsDoNotDragIt() {
        WorkState w = new WorkState();
        w.rules = WorkState.CAST_RULES;
        w.lean = "blade";
        w.scores.put(Stage.CAST, 0.6);
        w.integrity = 0.6;
        w.scores.put(Stage.SHAPE, 0.6);
        double bare = Grading.castScore(w);
        w.fit(new com.jams.relicforge.core.workshop.Fitting(com.jams.relicforge.core.workshop.FittingSlot.GRIP, "x", "", 1));
        assertTrue(Grading.castScore(w) > bare);
        // One per slot: a second grip replaces the first.
        assertNotNull(w.fit(new com.jams.relicforge.core.workshop.Fitting(com.jams.relicforge.core.workshop.FittingSlot.GRIP, "y", "", 0.9)));
        assertEquals(1, w.fittings.size());
    }

    @Test
    void workmanshipLeansTheStatsAndRoundTrips() {
        WorkState w = new WorkState();
        w.rules = WorkState.CAST_RULES;
        w.lean = "blade";
        w.integrity = 1;
        w.scores.put(Stage.SHAPE, 1.0);
        w.scores.put(Stage.FINISH, 1.0);
        w.fit(new com.jams.relicforge.core.workshop.Fitting(com.jams.relicforge.core.workshop.FittingSlot.GRIP, "x", "", 1));
        com.jams.relicforge.core.workshop.Workmanship wm = com.jams.relicforge.core.workshop.Workmanship.of(w);
        com.jams.relicforge.core.workshop.Workmanship back = com.jams.relicforge.core.workshop.Workmanship.decode(wm.encode());
        assertEquals(Finish.EDGE, back.finish());
        assertEquals(1, back.fittings().size());
        java.util.Map<String, Double> n = new java.util.LinkedHashMap<>(java.util.Map.of("damage", 10.0, "speed", 1.6, "durability", 500.0));
        var applied = back.apply(ArtifactKind.BLADE, n, java.util.Map.of());
        assertTrue(applied.numbers().get("damage") > 10);
        assertTrue(applied.numbers().get("speed") > 1.6);
        assertTrue(applied.numbers().get("durability") > 500);
        assertTrue(applied.stats().get("crit_chance") > 0);
        assertEquals(10.0, n.get("damage"), 1e-9); // the inputs are untouched
    }

    @Test
    void aSteadyLatheFollowsTheProfileAndAGreedyOneCatches() {
        com.jams.relicforge.core.workshop.LatheGame g = new com.jams.relicforge.core.workshop.LatheGame(5,
                com.jams.relicforge.core.workshop.FittingSlot.GRIP, 4, 1.0);
        // Sweep each column down to its target, a little at a time.
        for (int pass = 0; pass < 12 && !g.done(); pass++) {
            for (int c = 0; c < com.jams.relicforge.core.workshop.LatheGame.COLUMNS && !g.done(); c++) {
                double want = Math.max(g.target(c), g.radius(c) - 0.1);
                int aim = (int) Math.ceil(want * (com.jams.relicforge.core.workshop.LatheGame.AIM_STEPS - 1));
                g.tick(new com.jams.relicforge.core.workshop.LatheGame.Input(0, true, c, aim));
            }
        }
        assertEquals(0, g.catches());
        assertTrue(g.match() > 0.8, "match " + g.match());
        com.jams.relicforge.core.workshop.LatheGame r = com.jams.relicforge.core.workshop.LatheGame.replay(5,
                com.jams.relicforge.core.workshop.FittingSlot.GRIP, 4, 1.0, g.encode());
        assertEquals(g.score(), r.score(), 1e-9);
        com.jams.relicforge.core.workshop.LatheGame greedy = new com.jams.relicforge.core.workshop.LatheGame(5,
                com.jams.relicforge.core.workshop.FittingSlot.GRIP, 4, 1.0);
        greedy.tick(new com.jams.relicforge.core.workshop.LatheGame.Input(0, true, 3, 0));
        assertEquals(1, greedy.catches());
    }

    @Test
    void stitchingOnTheBeatAndSnugScoresAndReplays() {
        com.jams.relicforge.core.workshop.StitchGame g = new com.jams.relicforge.core.workshop.StitchGame(1, 1.0);
        List<String> log = new ArrayList<>();
        int held = (int) Math.round(com.jams.relicforge.core.workshop.StitchGame.TAUT * com.jams.relicforge.core.workshop.StitchGame.PULL);
        for (int i = 0; i < com.jams.relicforge.core.workshop.StitchGame.HOLES; i++) {
            int t = (i + 1) * com.jams.relicforge.core.workshop.StitchGame.BEAT;
            assertTrue(g.drive(t));
            g.pull(held);
            log.add("N," + t);
            log.add("P," + held);
        }
        assertTrue(g.done());
        assertEquals(1, g.score(), 1e-9);
        assertEquals(g.score(), com.jams.relicforge.core.workshop.StitchGame.replay(1, 1.0,
                com.jams.relicforge.core.workshop.StitchGame.lines(log)).score(), 1e-9);
        com.jams.relicforge.core.workshop.StitchGame slack = new com.jams.relicforge.core.workshop.StitchGame(1, 1.0);
        slack.drive(7);
        slack.pull(2);
        assertTrue(slack.spacing(0) < 1 && slack.tension(0) < 0.5);
    }
}
