package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.Program;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** When a carved array fires (rf92): its triggers, rest, charge, "every", delays and repeats, and its picks. */
class ArrayClockTest {
    private static Program.Step step(String type, boolean negated) {
        return new Program.Step(type, negated, Map.of());
    }

    private static Program program(List<Program.Step> triggers, boolean all, Program.Mods mods, double cost, int rest) {
        return new Program(triggers, all, List.of("enemies"), "nearest", 1, List.of(step("emit", false)), mods, cost, rest, 3, List.of());
    }

    @Test
    void triggersCombineWithAndOrAndNot() {
        Program any = program(List.of(step("ward", false), step("powered", false)), false, Program.Mods.NONE, 1, 10);
        Program all = program(List.of(step("ward", false), step("powered", true)), true, Program.Mods.NONE, 1, 10);
        assertTrue(ArrayClock.holds(any, s -> s.type().equals("powered")));
        assertFalse(ArrayClock.holds(any, s -> false));
        // "when a creature comes near and not powered"
        assertTrue(ArrayClock.holds(all, s -> s.type().equals("ward")));
        assertFalse(ArrayClock.holds(all, s -> true));
    }

    @Test
    void anArrayRestsAndPaysForEachFiring() {
        Program p = program(List.of(step("ward", false)), false, Program.Mods.NONE, 5, 10);
        ArrayClock c = new ArrayClock();
        assertFalse(c.trigger(0, p, 4), "can't pay");
        assertTrue(c.trigger(0, p, 5));
        assertEquals(1, c.due(0));
        assertTrue(c.resting(5));
        assertFalse(c.trigger(5, p, 100));
        assertTrue(c.trigger(10, p, 100));
    }

    @Test
    void delaysAndRepeatsQueueFiringsAndEverySkips() {
        Program p = program(List.of(step("ward", false)), false, new Program.Mods(1, 3, 20, 1, false, false, 1), 1, 5);
        ArrayClock c = new ArrayClock();
        assertTrue(c.trigger(100, p, 10));
        assertEquals(0, c.due(119));
        assertEquals(1, c.due(120));
        assertEquals(1, c.due(120 + ArrayClock.REPEAT_GAP));
        assertEquals(1, c.due(200));
        assertTrue(c.idle());

        Program every3 = program(List.of(step("ward", false)), false, new Program.Mods(1, 1, 0, 1, false, false, 3), 1, 5);
        ArrayClock e = new ArrayClock();
        int fired = 0;
        for (long t = 0; t < 90; t += 5) if (e.trigger(t, every3, 100)) fired++;
        assertEquals(6, fired, "every third of 18 chances");
    }

    @Test
    void aPulseComesRoundOncePerPeriod() {
        ArrayClock c = new ArrayClock();
        assertTrue(c.pulse(0, 40));
        assertFalse(c.pulse(39, 40));
        assertTrue(c.pulse(40, 40));
    }

    @Test
    void picksTakeNearestWeakestOrStrongest() {
        List<ArrayClock.Candidate<String>> from = List.of(
                new ArrayClock.Candidate<>("near", 1, 20), new ArrayClock.Candidate<>("weak", 4, 2), new ArrayClock.Candidate<>("tough", 6, 80));
        assertEquals(List.of("near"), ArrayClock.pick(from, "nearest", 1));
        assertEquals(List.of("weak"), ArrayClock.pick(from, "weakest", 1));
        assertEquals(List.of("tough", "near"), ArrayClock.pick(from, "strongest", 2));
        assertEquals(Set.of("near", "weak", "tough"), Set.copyOf(ArrayClock.pick(from, "all", 6)));
    }
}
