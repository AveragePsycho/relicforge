package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Echo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 9: an Echo replays exactly what was done, in order, at the same hour. */
class EchoTest {
    @Test
    void replaysTheLineKeyedAndTheKnocks() {
        List<Echo.Act> acts = List.of(new Echo.Act(Echo.Kind.PANEL, 0, new int[] {5, 9, 2}),
                new Echo.Act(Echo.Kind.KNOCK, 1, new int[] {3, 1}));
        List<Echo.Beat> b = Echo.beats(acts, 2);
        assertEquals(List.of(5, 9, 2), b.stream().filter(x -> x.move() == Echo.Move.KEY).map(Echo.Beat::value).toList());
        assertEquals(4, b.stream().filter(x -> x.move() == Echo.Move.KNOCK).count());
        assertTrue(b.stream().filter(x -> x.move() == Echo.Move.KNOCK).allMatch(x -> x.actor() == 1), "the one who knocked");
        for (int i = 1; i < b.size(); i++) assertTrue(b.get(i).tick() >= b.get(i - 1).tick(), "in order");
        // the knock groups are told apart by a longer pause
        List<Integer> knocks = b.stream().filter(x -> x.move() == Echo.Move.KNOCK).map(Echo.Beat::tick).toList();
        assertEquals(Echo.KNOCK, knocks.get(1) - knocks.get(0));
        assertTrue(knocks.get(3) - knocks.get(2) > Echo.KNOCK * 2);
        assertEquals(Echo.Move.LEAVE, b.get(b.size() - 1).move());
        assertTrue(Echo.length(acts, 2) > b.get(b.size() - 1).tick());
    }

    @Test
    void valveIsEveryonesHands() {
        List<Echo.Beat> b = Echo.beats(List.of(new Echo.Act(Echo.Kind.VALVE, 0, new int[0])), 3);
        assertEquals(Echo.VALVE_TURNS * 3, b.stream().filter(x -> x.move() == Echo.Move.TURN).count());
    }

    @Test
    void playsAtTheSameHour() {
        assertTrue(Echo.inHour(6000, 6000));
        assertTrue(Echo.inHour(6999, 6000));
        assertFalse(Echo.inHour(7000, 6000));
        assertTrue(Echo.inHour(24000 * 5 + 23500, 23400), "any day");
        assertTrue(Echo.inHour(24000 * 5 + 200, 23500), "across midnight");
        assertFalse(Echo.inHour(5000, 6000));
    }
}
