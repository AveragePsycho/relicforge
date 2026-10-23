package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Habits;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.fight.ControlShrug;
import com.jams.relicforge.core.fight.FightRead;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf485: bosses (and the Backrooms) read the fight, never the build, and leave anyone slower than the pace alone. */
class FightReadTest {
    private static final double MAX = 300;

    @Test
    void paceRunsFromTheLobbyToTheLibrary() {
        assertEquals(75, FightRead.paceSeconds(240), 1e-9);
        assertEquals(150, FightRead.paceSeconds(500), 1e-9);
        assertTrue(FightRead.paceSeconds(340) > 75 && FightRead.paceSeconds(340) < 150);
    }

    @Test
    void aSlowFightMeetsNothing() {
        // A new player: a fifth of its bar a minute against a 45 s pace. No pressure, so no plating, adaptation or answers.
        FightRead f = new FightRead(45, false);
        f.take(0, "fire", 10, MAX);
        double lost = 0;
        for (int s = 1; s <= 120; s++) {
            lost = Math.min(0.99, s / 300.0);
            f.sample(true, true, true);
            f.second(s * 20L, lost);
            assertEquals(0, f.pressure(s * 20L, lost), 1e-9);
        }
        assertEquals(0, f.plating(), 1e-9);
        assertEquals(0, f.adaptation(), 1e-9);
        assertNull(f.counter(2400, f.pressure(2400, lost)));
        FightRead.Blow b = f.take(2400, "fire", 20, MAX);
        assertEquals(20, b.amount(), 1e-9, "every point lands");
        assertEquals(ControlShrug.Answer.LAND, f.hold(2400, 0));
        assertEquals(ControlShrug.Answer.LAND, f.hold(2410, 0));
        assertEquals(ControlShrug.Answer.LAND, f.hold(2420, 0), "no shrug off pace");
    }

    @Test
    void aBurstMeetsPlatingAndAdaptation() {
        FightRead f = new FightRead(45, false);
        f.take(0, "fire", 1, MAX);
        // Half its bar in 5 s against a 45 s pace: full pressure.
        assertEquals(1, f.pressure(100, 0.5), 1e-9);
        f = hardened();
        assertEquals("fire", f.adapted());
        assertEquals(1, f.adaptation(), 1e-9);
        assertEquals(FightRead.PLATING_CAP, f.plating(), 1e-9);
        FightRead.Blow b = f.take(400, "fire", 100, MAX);
        double left = 100 * (1 - FightRead.ADAPT_MAX);
        assertEquals(100 * FightRead.ADAPT_MAX, b.resisted(), 1e-9, "its hardening cut off the fire");
        assertEquals(left * FightRead.PLATING_ABSORB, b.plated(), 1e-9);
        assertEquals(left * (1 - FightRead.PLATING_ABSORB), b.amount(), 1e-9);
    }

    @Test
    void anotherElementBreaksPlatingFasterAndSwitchingHalvesAdaptation() {
        FightRead fire = hardened(), cold = hardened();
        fire.take(400, "fire", 30, MAX);
        cold.take(400, "cold", 30, MAX);
        assertTrue(cold.plating() < fire.plating(), "off element breaks twice as fast");
        assertEquals(0, cold.cut("cold"), 1e-9, "not hardened to what it hasn't met");
        // Switch over: cold takes over the recent harm, and what it had built halves.
        for (int s = 0; s < 8; s++) cold.take(420 + s, "cold", 80, MAX);
        double before = cold.adaptation();
        cold.second(440, 0);
        assertEquals("cold", cold.adapted());
        assertTrue(cold.adaptation() < before * FightRead.SWITCH_KEEP + 1e-9);
    }

    private static FightRead hardened() {
        FightRead f = new FightRead(45, false);
        f.take(0, "fire", 1, MAX);
        for (int s = 1; s <= 12; s++) {
            f.take(s * 20L, "fire", 30, MAX);
            f.second(s * 20L, 0.5);
        }
        // A breather still well ahead of pace: its plating fills, its adaptation tops out.
        for (int s = 13; s <= 17; s++) f.second(s * 20L, 0.8);
        return f;
    }

    @Test
    void stageLinesHoldABurst() {
        double[] t = Mutant.THRESHOLDS;
        double floor = FightRead.gateFloor(MAX, 0, false, t);
        assertEquals(MAX * 2 / 3 - 0.5, floor, 1e-9);
        assertTrue(floor < MAX * 2 / 3, "the line is crossed, so it changes");
        assertEquals(floor, FightRead.gate(MAX, 0, floor), 1e-9, "a one-shot stops on the line");
        assertEquals(250, FightRead.gate(MAX, 250, floor), 1e-9, "above the line nothing's held");
        // Changing: the next line down holds.
        assertEquals(MAX / 3 - 0.5, FightRead.gateFloor(MAX, 0, true, t), 1e-9);
        assertEquals(MAX / 3 - 0.5, FightRead.gateFloor(MAX, 1, false, t), 1e-9);
        // The last stage has no line.
        assertEquals(-1, FightRead.gateFloor(MAX, 2, false, t), 1e-9);
        assertEquals(0, FightRead.gate(50, 0, -1), 1e-9);
    }

    @Test
    void bossesWithoutStagesAreHeldOnEachLineForABeat() {
        FightRead f = new FightRead(90, false);
        double floor = f.lineFloor(MAX, 0);
        assertEquals(MAX * 2 / 3 - 0.5, floor, 1e-9);
        assertTrue(f.lineHeld(10), "the first stop starts the hold");
        assertFalse(f.lineHeld(20));
        assertEquals(floor, f.lineFloor(MAX, 10 + FightRead.LINE_HOLD - 1), 1e-9, "still held");
        assertEquals(MAX / 3 - 0.5, f.lineFloor(MAX, 10 + FightRead.LINE_HOLD), 1e-9, "the beat's over: the next line");
        assertTrue(f.lineHeld(100));
        assertEquals(-1, f.lineFloor(MAX, 100 + FightRead.LINE_HOLD), 1e-9, "past the last line nothing holds");
        Map<String, Double> m = new LinkedHashMap<>(f.numbers());
        assertEquals(-1, FightRead.load(90, m, "").lineFloor(MAX, 500), 1e-9);
        f.reset();
        assertEquals(MAX * 2 / 3 - 0.5, f.lineFloor(MAX, 0), 1e-9);
    }

    @Test
    void habitsAreAnsweredOnlyUnderPressureAndNotTooOften() {
        FightRead f = new FightRead(45, false);
        for (int i = 0; i < 10; i++) f.sample(true, false, false);
        assertTrue(f.habit(FightRead.Tactic.AIR) > FightRead.HABIT);
        assertNull(f.counter(0, 0));
        assertEquals(FightRead.Tactic.AIR, f.counter(0, 0.5));
        assertNull(f.counter(100, 0.5), "cooling down");
        assertEquals(FightRead.Tactic.AIR, f.counter(FightRead.COUNTER_COOLDOWN, 0.5));
    }

    @Test
    void controlChainsAreShruggedUnderPressure() {
        ControlShrug c = new ControlShrug();
        assertEquals(ControlShrug.Answer.LAND, c.hold(0, true));
        assertEquals(ControlShrug.Answer.LAND, c.hold(40, true));
        assertEquals(ControlShrug.Answer.SHRUG, c.hold(80, true));
        assertEquals(ControlShrug.Answer.DENY, c.hold(100, true));
        assertEquals(ControlShrug.Answer.LAND, c.hold(80 + ControlShrug.FREE, true));
        // Spread out, they all land.
        ControlShrug slow = new ControlShrug();
        for (int i = 0; i < 5; i++) assertEquals(ControlShrug.Answer.LAND, slow.hold(i * 200L, true));
    }

    @Test
    void aWritTightensThePaceAndOnlyBeforeTheFight() {
        FightRead f = new FightRead(45, false);
        assertTrue(f.file());
        assertFalse(f.file());
        FightRead plain = new FightRead(45, false);
        plain.take(0, "fire", 1, MAX);
        f.take(0, "fire", 1, MAX);
        assertTrue(f.pressure(400, 0.5) > plain.pressure(400, 0.5));
        FightRead late = new FightRead(45, false);
        late.take(0, "fire", 1, MAX);
        assertFalse(late.file(), "not once it's begun");
    }

    @Test
    void itSavesAndLoads() {
        FightRead f = hardened();
        for (int i = 0; i < 10; i++) f.sample(false, true, false);
        f.gated(12);
        Map<String, Double> m = new LinkedHashMap<>(f.numbers());
        FightRead g = FightRead.load(45, m, f.adapted());
        assertEquals(f.adapted(), g.adapted());
        assertEquals(f.adaptation(), g.adaptation(), 1e-9);
        assertEquals(f.plating(), g.plating(), 1e-9);
        assertEquals(f.habit(FightRead.Tactic.RANGE), g.habit(FightRead.Tactic.RANGE), 1e-9);
        assertEquals(f.report(400, "x"), g.report(400, "x"));
        g.reset();
        assertFalse(g.started());
        assertEquals(0, g.plating(), 1e-9);
    }

    @Test
    void aStageLineRaisesAWardOnceAndItSaves() {
        FightRead f = new FightRead(75, false);
        double first = MAX * 2 / 3 - 0.5, second = MAX / 3 - 0.5;
        assertTrue(f.ward(first, MAX), "the first line wards it");
        assertTrue(f.warded());
        assertFalse(f.ward(first, MAX), "already up");
        f.unward();
        assertFalse(f.ward(first, MAX), "one ward a line");
        Map<String, Double> m = new LinkedHashMap<>(f.numbers());
        FightRead g = FightRead.load(75, m, "");
        assertFalse(g.ward(first, MAX), "still once a line after a reload");
        assertTrue(g.ward(second, MAX), "the next line wards it again");
        assertEquals(2, g.wards());
        g.reset();
        assertFalse(g.warded());
        assertTrue(g.ward(first, MAX), "a reset forgets its wards");
    }

    @Test
    void wardKnotsGrowWithThePartyAndAWrit() {
        assertEquals(2, FightRead.knots(1, false));
        assertEquals(3, FightRead.knots(2, false));
        assertEquals(FightRead.KNOTS_MAX, FightRead.knots(8, false));
        assertEquals(FightRead.KNOTS_MAX + 1, FightRead.knots(8, true));
        assertEquals(FightRead.KNOT_LEAST, FightRead.knotHealth(100), 1e-9);
        assertEquals(40, FightRead.knotHealth(1000), 1e-9);
    }

    // --- the Backrooms ---------------------------------------------------------------------------------------------

    @Test
    void slowKillsNeverWarmAPlayer() {
        double heat = 0;
        for (int i = 0; i < 30; i++) heat = Habits.heat(heat, Habits.killTicks(60, false) * 1.2, Habits.killTicks(60, false));
        assertEquals(0, heat, 1e-9);
        assertEquals(1, Habits.clockRate(heat), 1e-9);
        assertEquals(0, Habits.cut(heat), 1e-9);
        assertFalse(Habits.shrugs(heat));
    }

    @Test
    void quickKillsWarmAPlayerAndTheBackroomsAnswer() {
        double heat = 0;
        for (int i = 0; i < 20; i++) heat = Habits.heat(heat, 10, Habits.killTicks(60, false));   // half a second for a 6 s kill
        assertTrue(heat > 0.8, "was " + heat);
        assertTrue(Habits.clockRate(heat) > 1.8);
        assertTrue(Habits.cut(heat) > 0.2);
        assertTrue(Habits.shrugs(heat));
        Map<String, Double> shares = new LinkedHashMap<>();
        shares.put("lightning", 90.0);
        shares.put("physical", 20.0);
        assertEquals("lightning", Habits.habit(shares));
        shares.put("physical", 60.0);
        shares.put("fire", 60.0);
        assertEquals("", Habits.habit(shares), "no one element over half");
        assertEquals("", Habits.habit(Map.of("fire", 10.0)), "too little to read");
        assertEquals(0.5, Habits.fade(Habits.SHARE_HALF_LIFE), 1e-9);
    }
}
