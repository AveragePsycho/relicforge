package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.ResonanceGame;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.Twist;
import com.jams.relicforge.core.workshop.TwistRun;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf516: harder Fabled and Mythic relics: the rank bar, no Perfect into Mythic, tighter windows and the twists. */
class HarderForgingTest {
    /** A fusion of two {@code floor} relics that promises {@code rarity}, every stage scored {@code s}. */
    private static WorkState fusion(double s, Rarity floor, Rarity rarity) {
        WorkState w = new WorkState();
        w.kind = JobKind.FUSION;
        w.rarity = rarity;
        w.floor = floor == rarity ? null : floor;
        w.tier = WorkshopTier.RESONANT;
        w.elements = List.of("fire", "earth");
        for (Stage st : Stage.values()) w.scores.put(st, s);
        w.hardness = 0.7;
        return w;
    }

    @Test
    void aPromotionOnlyHoldsForAGoodEnoughForging() {
        assertEquals(Rarity.FABLED, Grading.grade(fusion(0.7, Rarity.RARE, Rarity.FABLED)).rarity(), "Fine holds a Fabled");
        assertEquals(Rarity.RARE, Grading.grade(fusion(0.6, Rarity.RARE, Rarity.FABLED)).rarity(), "Plain settles at the inputs' rank");
        assertEquals(Rarity.MYTHIC, Grading.grade(fusion(0.85, Rarity.FABLED, Rarity.MYTHIC)).rarity(), "Masterwork holds a Mythic");
        assertEquals(Rarity.FABLED, Grading.grade(fusion(0.75, Rarity.FABLED, Rarity.MYTHIC)).rarity(), "Fine doesn't");
        assertEquals(Quality.FINE, Grading.grade(fusion(0.75, Rarity.FABLED, Rarity.MYTHIC)).quality(), "the quality stands either way");
        // A settled work isn't dropped again by the altar.
        WorkState shaky = fusion(0.6, Rarity.FABLED, Rarity.MYTHIC);
        shaky.scores.put(Stage.RESONANCE, 0.3);
        assertEquals(Rarity.FABLED, Grading.grade(shaky).rarity());
        // Nothing promoted, nothing to hold: a Fabled made from ten Fabled shards keeps its rank.
        WorkState shards = fusion(0.5, Rarity.FABLED, Rarity.FABLED);
        shards.kind = JobKind.SHARDS;
        assertEquals(Rarity.FABLED, Grading.grade(shards).rarity());
        // A Phoenix Cinder retry can still meet the bar (7A).
        WorkState retried = fusion(0.9, Rarity.RARE, Rarity.FABLED);
        retried.retried.add(Stage.SHAPE);
        assertEquals(Rarity.FABLED, Grading.grade(retried).rarity());
    }

    @Test
    void aPerfectForgingNeverLiftsARelicIntoMythic() {
        assertEquals(Rarity.FABLED, Grading.grade(fusion(1, Rarity.FABLED, Rarity.FABLED)).rarity(), "Fabled + Rare stays Fabled");
        assertEquals(Rarity.FABLED, Grading.grade(fusion(1, Rarity.RARE, Rarity.FABLED)).rarity(), "two Rares make a Fabled, no more");
        assertEquals(Rarity.FABLED, Grading.grade(fusion(1, Rarity.RARE, Rarity.RARE)).rarity(), "Perfect still lifts into Fabled");
        WorkState artifact = fusion(1, Rarity.FABLED, Rarity.FABLED);
        artifact.kind = JobKind.ARTIFACT;
        assertEquals(Rarity.MYTHIC, Grading.grade(artifact).rarity(), "artifacts are untouched");
    }

    @Test
    void skippingNeverPromotesIntoFabledOrMythic() {
        WorkState w = fusion(0, Rarity.RARE, Rarity.FABLED);
        w.skipped = true;
        assertEquals(Rarity.RARE, Grading.grade(w).rarity());
        WorkState low = fusion(0, Rarity.UNCOMMON, Rarity.RARE);
        low.skipped = true;
        assertEquals(Rarity.RARE, Grading.grade(low).rarity(), "below Fabled the inputs' rank stands");
    }

    @Test
    void worksBegunBeforeKeepTheOldRules() {
        WorkState old = fusion(0.5, Rarity.RARE, Rarity.FABLED);
        old.rules = 0;
        assertEquals(Rarity.FABLED, Grading.grade(old).rarity());
        WorkState perfect = fusion(1, Rarity.FABLED, Rarity.FABLED);
        perfect.rules = 0;
        assertEquals(Rarity.MYTHIC, Grading.grade(perfect).rarity());
        assertFalse(old.harder());
        assertEquals(Twist.NONE, old.twist(Stage.HEAT));
    }

    @Test
    void betterStationsWidenNothingForFabledAndMythicWork() {
        assertEquals(WorkshopTier.CRUDE.window, WorkshopTier.RESONANT.window(Rarity.FABLED), 1e-9);
        assertEquals(WorkshopTier.CRUDE.window, WorkshopTier.TEMPERED.window(Rarity.FABLED), 1e-9);
        assertTrue(WorkshopTier.RESONANT.window(Rarity.MYTHIC) < WorkshopTier.CRUDE.window);
        assertEquals(WorkshopTier.RESONANT.window, WorkshopTier.RESONANT.window(Rarity.RARE), 1e-9);
    }

    @Test
    void fabledMeetsOneTwistAndMythicTwoAtDifferentStations() {
        for (long seed = 0; seed < 300; seed++) {
            assertTrue(Twist.roll(seed, Rarity.RARE, 3).isEmpty());
            assertEquals(1, Twist.roll(seed, Rarity.FABLED, 3).size());
            Map<Stage, Twist> mythic = Twist.roll(seed, Rarity.MYTHIC, 3);
            assertEquals(2, mythic.size());
            mythic.forEach((s, t) -> {
                assertNotEquals(Stage.INSCRIBE, s);
                assertTrue(t == Twist.LUCKY || t.stage == s, t + " at " + s);
            });
            assertFalse(Twist.roll(seed, Rarity.MYTHIC, 1).containsKey(Stage.RESONANCE), "no altar for one element");
            assertEquals(Twist.roll(seed, Rarity.MYTHIC, 3), Twist.roll(seed, Rarity.MYTHIC, 3), "seeded");
        }
        Set<Twist> seen = EnumSet.noneOf(Twist.class);
        for (long seed = 0; seed < 600; seed++) seen.addAll(Twist.roll(seed, Rarity.MYTHIC, 3).values());
        assertEquals(EnumSet.complementOf(EnumSet.of(Twist.NONE)), seen, "every twist turns up");
        WorkState w = fusion(0.5, Rarity.RARE, Rarity.FABLED);
        w.seed = 7;
        assertTrue(w.harder());
        int met = 0;
        for (Stage s : Stage.values()) if (w.twist(s).any()) met++;
        assertEquals(1, met);
    }

    @Test
    void twistsCanGoEitherWay() {
        assertTrue(Twist.GOLDEN_EMBER.delta(true) > 0 && Twist.GOLDEN_EMBER.delta(false) < 0);
        assertTrue(Twist.TREMOR.delta(true) > 0 && Twist.TREMOR.delta(false) < Twist.GOLDEN_EMBER.delta(false), "a hazard costs more to fail");
        assertTrue(Twist.LUCKY.delta(false) > 0);
        TwistRun lucky = new TwistRun(Twist.LUCKY, 0, 1, 1);
        assertEquals(TwistRun.State.WON, lucky.state());
        assertEquals(0.54, lucky.apply(0.5), 1e-9);
        TwistRun run = new TwistRun(Twist.GOLDEN_EMBER, 10, 4, 2);
        run.count(false);
        run.count(false);
        run.count(false);
        assertEquals(TwistRun.State.LOST, run.state(), "lost once too few can be good");
        TwistRun open = new TwistRun(Twist.TREMOR, 10, 4, 1);
        open.finish();
        assertEquals(TwistRun.State.LOST, open.state(), "a twist never reached is lost");
    }

    /** A furnace played by a smith who pumps at most ten times a second toward the band's middle (or the ember while it glows). */
    private static HeatGame furnace(Twist t, long seed) {
        HeatGame g = new HeatGame(0.3, 1.0, seed).twist(t);
        int last = -9;
        while (!g.done()) {
            double aim = g.ember() ? g.emberCentre(g.ticks() + 6) : g.centreAt(g.ticks() + 6);
            if (g.temperature() < aim - 0.005 && g.ticks() - last >= 2) {
                g.pump();
                last = g.ticks();
            }
            g.tick();
        }
        return g;
    }

    @Test
    void theFurnacesTwists() {
        int embers = 0, drafts = 0;
        for (long seed = 0; seed < 40; seed++) {
            if (furnace(Twist.GOLDEN_EMBER, seed).twistRun().state() == TwistRun.State.WON) embers++;
            if (furnace(Twist.BACKDRAFT, seed).twistRun().state() == TwistRun.State.WON) drafts++;
        }
        assertTrue(embers >= 10 && embers < 40, "the ember is a real chance, not a given: " + embers + "/40");
        assertTrue(drafts >= 20, "a smith who follows the preview mostly rides a backdraft out: " + drafts + "/40");
        HeatGame missed = new HeatGame(0.2, 1.0, 11).twist(Twist.GOLDEN_EMBER);
        while (!missed.done()) missed.tick();
        assertEquals(TwistRun.State.LOST, missed.twistRun().state());

        HeatGame drafted = new HeatGame(0.2, 1.0, 11).twist(Twist.BACKDRAFT);
        HeatGame calm = new HeatGame(0.2, 1.0, 11);
        TwistRun run = drafted.twistRun();
        int held = run.start + HeatGame.LURCH_EASE + 4;
        assertEquals(HeatGame.LURCH, Math.abs(drafted.centreAt(held) - calm.centreAt(held)), 1e-9, "the band is thrown");
        assertEquals(drafted.centreAt(run.start - 1), calm.centreAt(run.start - 1), 1e-9, "not before");
        assertTrue(drafted.centreAt(held) + drafted.half < HeatGame.MELT, "never into a melt");
    }

    @Test
    void theAnvilsTwists() {
        AnvilGame gold = new AnvilGame(1.0, 3).twist(Twist.GOLDEN_STRIKE);
        while (!gold.done()) {
            for (int i = 0; i < 40000 && Math.abs(gold.marker() - gold.mark()) > 0.003; i++) gold.advance(0.01);
            gold.strike(gold.heavy());
        }
        assertEquals(TwistRun.State.WON, gold.twistRun().state(), "dead centre lands the golden strike");
        AnvilGame fast = new AnvilGame(1.0, 3).twist(Twist.DOUBLE_TIME);
        AnvilGame normal = new AnvilGame(1.0, 3);
        int at = fast.twistRun().start;
        for (int i = 0; i < at; i++) {
            fast.strike();
            normal.strike();
        }
        assertTrue(fast.doubleTime());
        assertEquals(normal.period() / AnvilGame.DOUBLE_TIME, fast.period(), 1e-9, "the marker races");
        AnvilGame absent = new AnvilGame(1.0, 3).twist(Twist.DOUBLE_TIME);
        for (int i = 0; i < 100000 && !absent.done(); i++) absent.advance(1);
        assertEquals(TwistRun.State.LOST, absent.twistRun().state());
        assertEquals(0, absent.form(), 1e-9, "a disaster stays at nothing");
    }

    @Test
    void theAltarsTwists() {
        SynergyTable t = new SynergyTable().set("fire", "earth", 2);
        ResonanceGame tremor = new ResonanceGame(List.of("fire", "earth"), t, 1.0, 5).twist(Twist.TREMOR);
        for (int pass = 0; pass < 12; pass++) for (int i = 0; i < tremor.rings(); i++) tremor.turn(i, -tremor.angle(i));
        tremor.seal();
        assertFalse(tremor.done(), "the altar won't seal before the twist has played out");
        while (tremor.twistRun().open()) {
            tremor.tick();
            for (int pass = 0; pass < 12; pass++) for (int i = 0; i < tremor.rings(); i++) tremor.turn(i, -tremor.angle(i));
        }
        assertEquals(TwistRun.State.WON, tremor.twistRun().state(), "set back in time");
        tremor.seal();
        assertTrue(tremor.done());

        ResonanceGame fork = new ResonanceGame(List.of("fire", "earth"), t, 1.0, 5).twist(Twist.TUNING_FORK);
        while (!fork.done()) fork.tick();
        assertEquals(TwistRun.State.LOST, fork.twistRun().state(), "left alone, the fork's ring drifts off true");
    }

    @Test
    void theTroughsTwistsReplayOnTheServer() {
        for (Twist tw : List.of(Twist.GOLDEN_DRAW, Twist.COLD_SNAP)) {
            QuenchGame g = new QuenchGame(Medium.WATER, 0.9, 1.0).twist(tw, 21);
            while (!g.done()) {
                g.dip(g.dipped() ? g.gap() < g.line() * 0.95 : g.gap() < g.line() * QuenchGame.EASE);
                g.tick();
            }
            assertTrue(g.twistRun().resolved(), tw + " settles");
            QuenchGame r = QuenchGame.replay(Medium.WATER, 0.9, 1.0, g.toggles(), tw, 21);
            assertEquals(g.score(), r.score(), 0, tw + " replays exactly");
            assertEquals(g.twistRun().state(), r.twistRun().state());
        }
        QuenchGame held = new QuenchGame(Medium.WATER, 0.9, 1.0).twist(Twist.COLD_SNAP, 21);
        held.dip(true);
        while (!held.done()) held.tick();
        assertEquals(TwistRun.State.LOST, held.twistRun().state(), "a plunge held through the cold snap strains");
    }
}
