package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.alchemy.SealGame;
import com.jams.relicforge.core.alchemy.SteepGame;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The alchemy lab's four minigames (rf113), played well and badly. */
class AlchemyGamesTest {
    private static final List<Double> TARGETS = List.of(0.3, 0.55, 0.75);

    /** Grinds at a steady pace until the needle reaches the band's centre, then tips. */
    private static GrindGame grindWell(double speed) {
        GrindGame g = new GrindGame(TARGETS, 1.0);
        while (!g.done()) {
            if (g.fineness() >= g.target(g.index())) g.tip();
            else {
                g.grind(speed);
                g.tick();
            }
        }
        return g;
    }

    @Test
    void steadyGrindingIsAFullYield() {
        GrindGame g = grindWell(0.3);
        assertTrue(g.score() > 0.95, "score " + g.score());
        assertFalse(g.scorched());
        assertTrue(g.ticks() >= GrindGame.leastTicks(TARGETS, 1.0), g.ticks() + " vs " + GrindGame.leastTicks(TARGETS, 1.0));
    }

    @Test
    void wildGrindingScattersPowder() {
        GrindGame g = grindWell(1.4);
        assertTrue(g.scatter() > 0.1);
        assertTrue(g.score() < grindWell(0.3).score() - 0.1);
    }

    @Test
    void grindingPastTheBandScorches() {
        GrindGame g = new GrindGame(List.of(0.3), 1.0);
        while (!g.done()) {
            g.grind(0.3);
            g.tick();
        }
        assertTrue(g.scorched());
        assertTrue(g.score() < 0.5);
    }

    @Test
    void tippingTooEarlyGrindsPoorly() {
        GrindGame g = new GrindGame(List.of(0.6), 1.0);
        for (int i = 0; i < 30; i++) {
            g.grind(0.3);
            g.tick();
        }
        g.tip();
        assertTrue(g.score() < 0.6);
    }

    @Test
    void steepingOnTheBloomIsPotent() {
        SteepGame s = new SteepGame(List.of(0.1, 0.4, 0.8), 0.2, 0, 1.0, 42);
        while (!s.done()) {
            s.stir(0.3);
            if (SteepGame.distance(s.hue(), s.blooms.get(s.index())) < s.tolerance * 0.3) s.drop();
            else s.tick();
        }
        assertEquals(0, s.boilovers());
        assertTrue(s.score() > 0.9, "score " + s.score());
    }

    @Test
    void droppingAtRandomIsWeak() {
        SteepGame s = new SteepGame(List.of(0.1, 0.4, 0.8), 0.2, 0, 1.0, 42);
        // The brew starts somewhere on the wheel: drop everything at once, wherever it is.
        double far = 0;
        for (double b : s.blooms) far += SteepGame.distance(s.hue(), b);
        s.drop();
        s.drop();
        s.drop();
        assertTrue(far > 0.2 ? s.score() < 0.8 : s.score() <= 1);
    }

    @Test
    void clashingUnstirredBrewsBoilOver() {
        assertEquals(1, SteepGame.clashes(Map.of("mend", 2.0, "rot", 1.0, "ward", 3.0)));
        SteepGame s = new SteepGame(List.of(0.5), 0.8, 2, 1.0, 7);
        for (int i = 0; i < 400; i++) s.tick();
        assertTrue(s.boilovers() >= 2);
    }

    @Test
    void cuttingTheHeartCleanlyIsClear() {
        DistilGame d = new DistilGame(0.2, 1.0, 9);
        d.flame(0.7);
        while (!d.done()) {
            if (d.receiver() == 0 && d.volume() >= d.heads + d.tolerance) d.swap();
            if (d.receiver() == 1 && d.volume() >= d.tails - d.tolerance) d.swap();
            d.tick();
        }
        assertTrue(d.score() > 0.8, "score " + d.score());
        assertTrue(d.ticks() >= DistilGame.leastTicks());
        assertTrue(d.cloud() >= 0, "cloud");
    }

    @Test
    void catchingEverythingIsCloudy() {
        DistilGame d = new DistilGame(0.2, 1.0, 9);
        d.flame(0.7);
        d.swap();
        while (!d.done()) d.tick();
        assertTrue(d.score() < 0.5, "score " + d.score());
    }

    @Test
    void neverSwappingCatchesNothing() {
        DistilGame d = new DistilGame(0.2, 1.0, 9);
        d.flame(1);
        while (!d.done()) d.tick();
        assertEquals(0, d.score());
    }

    @Test
    void aBoilingStillSpitsIntoTheCatch() {
        DistilGame calm = new DistilGame(0.2, 1.0, 9), hot = new DistilGame(0.2, 1.0, 9);
        calm.flame(0.7);
        hot.flame(1);
        for (DistilGame d : List.of(calm, hot)) {
            while (!d.done()) {
                if (d.receiver() == 0 && d.volume() >= d.heads + d.tolerance) d.swap();
                if (d.receiver() == 1 && d.volume() >= d.tails - d.tolerance) d.swap();
                d.tick();
            }
        }
        assertTrue(hot.score() < calm.score() - 0.1, hot.score() + " vs " + calm.score());
    }

    @Test
    void aCleanPourAndPressSealsWell() {
        SealGame s = new SealGame(1.0, 3);
        while (!s.poured()) {
            s.pour(s.wax() < SealGame.POUR_TARGET - 0.005);
            s.tick();
        }
        while (!s.setting()) {
            if (Math.abs(s.cursor() - SealGame.MARK) < s.pressHalf * 0.3) s.pressDown();
            else s.tick();
        }
        // Held while the wax sets (rf187).
        while (!s.done()) {
            if (s.held() >= SealGame.SET) s.pressUp();
            else s.tick();
        }
        assertTrue(s.score() > 0.9, "score " + s.score());
        assertTrue(s.ticks() >= SealGame.leastTicks());
    }

    @Test
    void overpouringSpills() {
        SealGame s = new SealGame(1.0, 3);
        while (!s.poured()) {
            s.pour(true);
            s.tick();
        }
        assertEquals(1.0, s.wax(), 1e-9);
        s.press();
        assertTrue(s.score() < 0.7);
    }
}
